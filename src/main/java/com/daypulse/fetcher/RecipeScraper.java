package com.daypulse.fetcher;

import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.interfaces.RecipeSource;
import com.daypulse.logic.IngredientParser;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

/**
 * {@link RecipeSource} that parses recipe URLs using schema.org JSON-LD ({@code Recipe},
 * {@code @graph}, arrays, {@code HowToStep}, {@code HowToSection}, ISO-8601 durations, varied
 * {@code recipeYield}) with a Jsoup HTML heuristic fallback and clear paywall/bot-block diagnostics.
 */
public class RecipeScraper implements RecipeSource {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+)");

    private final HttpGateway http;

    public RecipeScraper(HttpGateway http) {
        this.http = http;
    }

    @Override
    public String getSourceName() {
        return "Web Recipe URL";
    }

    @Override
    public boolean worksOffline() {
        return false;
    }

    @Override
    public List<Recipe> search(String query) throws NetworkUnavailableException, ParseFailedException {
        Recipe found = findByIdOrUrl(query);
        if (found != null) {
            return List.of(found);
        }
        return List.of();
    }

    @Override
    public Recipe findByIdOrUrl(String url) throws NetworkUnavailableException, ParseFailedException {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith("http://")
                && !trimmed.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw new ParseFailedException("Enter a full recipe URL starting with https:// or http://");
        }
        HttpResponseData response = http.get(trimmed);
        int status = response.statusCode();
        if (status == 401 || status == 402 || status == 403 || status == 429) {
            throw new ParseFailedException("Access denied or gated on this site (HTTP " + status
                    + ") — CookShift does not bypass paywalls or anti-bot checks.");
        }
        if (status == 404) {
            throw new ParseFailedException("Recipe page not found (HTTP 404). Check the URL.");
        }
        if (status < 200 || status >= 400) {
            throw new NetworkUnavailableException("Recipe page returned HTTP " + status);
        }
        return parseHtml(trimmed, response.body());
    }

    /**
     * Parses raw HTML directly into a normalized {@link Recipe}. Package/test friendly without network I/O.
     */
    public Recipe parseHtml(String sourceUrl, String html) throws ParseFailedException {
        if (html == null || html.isBlank()) {
            throw new ParseFailedException("Recipe page returned an empty body.");
        }
        Document doc = Jsoup.parse(html, sourceUrl);
        detectPaywallOrBotGate(doc, html);

        Recipe fromJsonLd = extractFromJsonLd(sourceUrl, doc);
        if (fromJsonLd != null) {
            return fromJsonLd;
        }

        Recipe fromHeuristic = extractHeuristic(sourceUrl, doc);
        if (fromHeuristic != null) {
            return fromHeuristic;
        }

        throw new ParseFailedException(
                "Could not find schema.org Recipe data or clear ingredient/step lists on this page "
                        + "(it may require JavaScript rendering or be behind a paywall).");
    }

    private static void detectPaywallOrBotGate(Document doc, String rawHtml) throws ParseFailedException {
        String titleLower = doc.title().toLowerCase(Locale.ROOT);
        String bodyLower = rawHtml.toLowerCase(Locale.ROOT);
        if (titleLower.contains("just a moment")
                || titleLower.contains("attention required")
                || bodyLower.contains("cf-chl-")
                || bodyLower.contains("g-recaptcha")
                || bodyLower.contains("hcaptcha")) {
            throw new ParseFailedException(
                    "This site is protected by a browser verification or CAPTCHA challenge — cannot read automatically.");
        }
        if ((bodyLower.contains("subscribe to continue") || bodyLower.contains("this recipe is for subscribers"))
                && doc.select("script[type=application/ld+json]").isEmpty()) {
            throw new ParseFailedException(
                    "This recipe appears to be behind a subscription paywall.");
        }
    }

    private static Recipe extractFromJsonLd(String sourceUrl, Document doc) {
        Elements scripts = doc.select("script[type=application/ld+json]");
        for (Element script : scripts) {
            String rawJson = script.data();
            if (rawJson.isBlank()) {
                rawJson = script.html();
            }
            if (rawJson.isBlank()) {
                continue;
            }
            try {
                JsonElement root = JsonParser.parseString(rawJson.trim());
                JsonObject recipeObj = findRecipeObject(root);
                if (recipeObj != null) {
                    return mapJsonLdRecipe(sourceUrl, doc, recipeObj);
                }
            } catch (Exception ignored) {
                // Malformed JSON-LD block; continue checking other script tags or fallback.
            }
        }
        return null;
    }

    static JsonObject findRecipeObject(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                JsonObject found = findRecipeObject(child);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        if (!element.isJsonObject()) {
            return null;
        }
        JsonObject obj = element.getAsJsonObject();
        if (isRecipeType(obj.get("@type"))
                && (obj.has("recipeIngredient") || obj.has("recipeInstructions"))) {
            return obj;
        }
        if (obj.has("@graph")) {
            JsonObject fromGraph = findRecipeObject(obj.get("@graph"));
            if (fromGraph != null) {
                return fromGraph;
            }
        }
        if (obj.has("mainEntity")) {
            JsonObject fromMain = findRecipeObject(obj.get("mainEntity"));
            if (fromMain != null) {
                return fromMain;
            }
        }
        return null;
    }

    private static boolean isRecipeType(JsonElement typeEl) {
        if (typeEl == null || typeEl.isJsonNull()) {
            return false;
        }
        if (typeEl.isJsonPrimitive()) {
            String v = typeEl.getAsString();
            return "Recipe".equalsIgnoreCase(v) || v.endsWith("/Recipe");
        }
        if (typeEl.isJsonArray()) {
            for (JsonElement item : typeEl.getAsJsonArray()) {
                if (isRecipeType(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Recipe mapJsonLdRecipe(String sourceUrl, Document doc, JsonObject obj) {
        String title = firstNonBlank(
                textValue(obj.get("name")),
                textValue(obj.get("headline")),
                doc.title());
        String category = firstNonBlank(textValue(obj.get("recipeCategory")), "Scraped Recipe");
        String area = firstNonBlank(textValue(obj.get("recipeCuisine")), extractHostLabel(sourceUrl));
        String imageUrl = extractImageUrl(obj.get("image"));
        int servings = parseYield(obj.get("recipeYield"));
        int prepMins = parseDurationMinutes(obj.get("prepTime"));
        int cookMins = parseDurationMinutes(obj.get("cookTime"));
        if (prepMins == 0 && cookMins == 0) {
            cookMins = parseDurationMinutes(obj.get("totalTime"));
        }

        List<Ingredient> ingredients = new ArrayList<>();
        JsonElement ingEl = obj.get("recipeIngredient");
        if (ingEl != null && ingEl.isJsonArray()) {
            for (JsonElement item : ingEl.getAsJsonArray()) {
                String text = Jsoup.parse(textValue(item)).text().trim();
                if (!text.isBlank()) {
                    ingredients.add(IngredientParser.parseLine(text));
                }
            }
        }

        List<String> stepTexts = new ArrayList<>();
        collectInstructions(obj.get("recipeInstructions"), stepTexts);
        List<RecipeStep> steps = new ArrayList<>();
        for (int i = 0; i < stepTexts.size(); i++) {
            steps.add(RecipeStep.fromInstruction(i + 1, stepTexts.get(i)));
        }

        String host = extractHostLabel(sourceUrl);
        return new Recipe(
                "url:" + Integer.toHexString(sourceUrl.hashCode()),
                title,
                category,
                area,
                sourceUrl,
                imageUrl,
                servings,
                prepMins,
                cookMins,
                ingredients,
                steps,
                "Recipe URL (" + host + ")");
    }

    private static void collectInstructions(JsonElement el, List<String> out) {
        if (el == null || el.isJsonNull()) {
            return;
        }
        if (el.isJsonPrimitive()) {
            String plain = Jsoup.parse(el.getAsString()).text().trim();
            if (!plain.isBlank()) {
                for (String part : plain.split("\\r?\\n+")) {
                    String s = part.trim();
                    if (!s.isBlank()) {
                        out.add(s);
                    }
                }
            }
            return;
        }
        if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                collectInstructions(child, out);
            }
            return;
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            String type = textValue(obj.get("@type"));
            if ("HowToSection".equalsIgnoreCase(type) || obj.has("itemListElement")) {
                collectInstructions(obj.get("itemListElement"), out);
                return;
            }
            String stepText = firstNonBlank(
                    textValue(obj.get("text")),
                    textValue(obj.get("name")));
            String plain = Jsoup.parse(stepText).text().trim();
            if (!plain.isBlank()) {
                out.add(plain);
            }
        }
    }

    static int parseYield(JsonElement yieldEl) {
        if (yieldEl == null || yieldEl.isJsonNull()) {
            return 4;
        }
        if (yieldEl.isJsonArray()) {
            for (JsonElement el : yieldEl.getAsJsonArray()) {
                int parsed = parseYieldString(textValue(el));
                if (parsed > 0) {
                    return parsed;
                }
            }
            return 4;
        }
        int parsed = parseYieldString(textValue(yieldEl));
        if (parsed > 0) {
            return parsed;
        }
        return 4;
    }

    private static int parseYieldString(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            int val = Integer.parseInt(m.group(1));
            return Math.max(1, Math.min(48, val));
        }
        return 0;
    }

    static int parseDurationMinutes(JsonElement durationEl) {
        String raw = textValue(durationEl);
        if (raw.isBlank()) {
            return 0;
        }
        if (raw.toUpperCase(Locale.ROOT).startsWith("P")) {
            try {
                return (int) Math.max(0, Duration.parse(raw.trim()).toMinutes());
            } catch (Exception ignored) {
                // Fall back to regex check below if site emitted non-standard ISO string like PT30M0S.
            }
        }
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return 0;
    }

    private static String extractImageUrl(JsonElement imageEl) {
        if (imageEl == null || imageEl.isJsonNull()) {
            return "";
        }
        if (imageEl.isJsonPrimitive()) {
            return imageEl.getAsString().trim();
        }
        if (imageEl.isJsonArray() && !imageEl.getAsJsonArray().isEmpty()) {
            return extractImageUrl(imageEl.getAsJsonArray().get(0));
        }
        if (imageEl.isJsonObject()) {
            return textValue(imageEl.getAsJsonObject().get("url"));
        }
        return "";
    }

    private static Recipe extractHeuristic(String sourceUrl, Document doc) {
        doc.select("nav, aside, footer, header, script, style, .advertisement, .ads, .comments, #comments").remove();

        String title = firstNonBlank(
                doc.select("h1").text(),
                doc.select("meta[property=og:title]").attr("content"),
                doc.title());

        Elements ingEls = doc.select(
                "[itemprop=recipeIngredient], .wprm-recipe-ingredient, .tasty-recipes-ingredients li, [class*=ingredient] li");
        List<Ingredient> ingredients = new ArrayList<>();
        for (Element el : ingEls) {
            String txt = el.text().trim();
            if (!txt.isBlank() && txt.length() < 180) {
                ingredients.add(IngredientParser.parseLine(txt));
            }
        }

        Elements stepEls = doc.select(
                "[itemprop=recipeInstructions] li, .wprm-recipe-instruction-text, .tasty-recipes-instructions li, [class*=instruction] li");
        if (stepEls.isEmpty()) {
            stepEls = doc.select("article ol li, main ol li");
        }
        List<RecipeStep> steps = new ArrayList<>();
        int num = 1;
        for (Element el : stepEls) {
            String txt = el.text().trim();
            if (txt.length() >= 8) {
                steps.add(RecipeStep.fromInstruction(num++, txt));
            }
        }

        if (ingredients.size() < 2 || steps.isEmpty()) {
            return null;
        }
        String host = extractHostLabel(sourceUrl);
        int estimatedCookMins = 0;
        for (int i = 0; i < steps.size(); i++) {
            estimatedCookMins += steps.get(i).durationMinutes();
        }
        return new Recipe(
                "html:" + Integer.toHexString(sourceUrl.hashCode()),
                title,
                "Web Recipe",
                host,
                sourceUrl,
                doc.select("meta[property=og:image]").attr("content"),
                4,
                10,
                estimatedCookMins,
                ingredients,
                steps,
                "Extracted HTML (" + host + ")");
    }

    private static String textValue(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return "";
        }
        if (el.isJsonPrimitive()) {
            return el.getAsString().trim();
        }
        if (el.isJsonArray() && !el.getAsJsonArray().isEmpty()) {
            return textValue(el.getAsJsonArray().get(0));
        }
        return "";
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String extractHostLabel(String url) {
        try {
            String host = java.net.URI.create(url).getHost();
            if (host == null) {
                return "Web";
            }
            return host.replaceFirst("^www\\.", "");
        } catch (Exception ex) {
            return "Web";
        }
    }
}
