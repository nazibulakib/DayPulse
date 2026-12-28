package com.daypulse.fetcher;

import com.daypulse.model.CacheEntry;
import com.daypulse.io.CacheStore;
import com.daypulse.io.Vault;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.exception.VaultException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.RecipeSource;
import com.daypulse.logic.IngredientParser;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

/**
 * {@link RecipeSource} backed by TheMealDB v1 free educational API (test key {@code "1"}).
 * Normalizes {@code strIngredient1..20} and {@code strMeasure1..20} pairs into structured
 * {@link Recipe} domain objects and caches results for 15 minutes with offline stale fallback.
 */
public class TheMealDbRecipeSource implements RecipeSource {

    public record SearchCachePayload(List<Recipe> recipes) {
    }

    private static final Logger LOG = Logger.getLogger(TheMealDbRecipeSource.class.getName());
    private static final String BASE_URL = "https://www.themealdb.com/api/json/v1/1";
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    private final HttpGateway http;
    private final CacheStore<SearchCachePayload> cacheStore;

    public TheMealDbRecipeSource(HttpGateway http, Vault vault) {
        this.http = http;
        if (vault != null) {
            this.cacheStore = vault.cache("themealdb", SearchCachePayload.class);
        } else {
            this.cacheStore = null;
        }
    }

    @Override
    public String getSourceName() {
        return "TheMealDB";
    }

    @Override
    public boolean worksOffline() {
        return false;
    }

    @Override
    public List<Recipe> search(String query) throws NetworkUnavailableException, ParseFailedException {
        String cleanQuery = "";
        if (query != null) {
            cleanQuery = query.trim();
        }
        String url;
        if (cleanQuery.isEmpty()) {
            url = BASE_URL + "/search.php?f=c";
        } else {
            url = BASE_URL + "/search.php?s=" + encode(cleanQuery);
        }
        String cacheKey = "search:" + cleanQuery.toLowerCase(Locale.ROOT);
        return fetchCachedOrLive(cacheKey, url);
    }

    @Override
    public Recipe findByIdOrUrl(String idOrUrl) throws NetworkUnavailableException, ParseFailedException {
        if (idOrUrl == null || idOrUrl.isBlank()) {
            return null;
        }
        String url = BASE_URL + "/lookup.php?i=" + encode(idOrUrl.trim());
        List<Recipe> found = fetchCachedOrLive("lookup:" + idOrUrl.trim(), url);
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    public Recipe randomRecipe() throws NetworkUnavailableException, ParseFailedException {
        HttpResponseData response = http.get(BASE_URL + "/random.php");
        if (!response.isSuccess()) {
            throw new NetworkUnavailableException("TheMealDB HTTP " + response.statusCode());
        }
        List<Recipe> list = parseMealsResponse(response.body());
        if (list.isEmpty()) {
            return null;
        }
        return list.get(0);
    }

    private List<Recipe> fetchCachedOrLive(String cacheKey, String url)
            throws NetworkUnavailableException, ParseFailedException {
        if (cacheStore != null) {
            CacheEntry<SearchCachePayload> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh != null) {
                return List.copyOf(fresh.value().recipes());
            }
        }
        try {
            HttpResponseData response = http.get(url);
            if (!response.isSuccess()) {
                throw new NetworkUnavailableException("TheMealDB returned HTTP " + response.statusCode());
            }
            List<Recipe> recipes = parseMealsResponse(response.body());
            if (cacheStore != null) {
                saveQuietly(cacheKey, recipes);
            }
            return recipes;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<SearchCachePayload> stale = cacheStore.getStale(cacheKey);
                if (stale != null) {
                    return List.copyOf(stale.value().recipes());
                }
            }
            throw ex;
        }
    }

    public static List<Recipe> parseMealsResponse(String jsonBody) throws ParseFailedException {
        try {
            JsonElement rootEl = JsonParser.parseString(jsonBody);
            if (!rootEl.isJsonObject()) {
                throw new ParseFailedException("Unexpected TheMealDB response structure.");
            }
            JsonObject root = rootEl.getAsJsonObject();
            JsonElement mealsEl = root.get("meals");
            if (mealsEl == null || mealsEl.isJsonNull()) {
                return List.of();
            }
            if (!mealsEl.isJsonArray()) {
                throw new ParseFailedException("Expected 'meals' array from TheMealDB.");
            }
            JsonArray arr = mealsEl.getAsJsonArray();
            List<Recipe> recipes = new ArrayList<>();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                Recipe normalized = normalizeMealObject(el.getAsJsonObject());
                if (normalized != null) {
                    recipes.add(normalized);
                }
            }
            return List.copyOf(recipes);
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Failed parsing TheMealDB JSON: " + ex.getMessage(), ex);
        }
    }

    private static Recipe normalizeMealObject(JsonObject meal) {
        String id = getString(meal, "idMeal");
        String title = getString(meal, "strMeal");
        if (title.isBlank()) {
            return null;
        }
        String category = getString(meal, "strCategory");
        String area = getString(meal, "strArea");
        String thumb = getString(meal, "strMealThumb");
        String source = getString(meal, "strSource");
        if (source.isBlank()) {
            source = "https://www.themealdb.com/meal/" + id;
        }

        List<Ingredient> ingredients = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            String ingName = getString(meal, "strIngredient" + i);
            String measure = getString(meal, "strMeasure" + i);
            if (!ingName.isBlank()) {
                ingredients.add(IngredientParser.parsePair(measure, ingName));
            }
        }

        List<RecipeStep> steps = splitInstructions(getString(meal, "strInstructions"));
        int estimatedCookMins = 0;
        for (int i = 0; i < steps.size(); i++) {
            estimatedCookMins += steps.get(i).durationMinutes();
        }

        return new Recipe(
                "themealdb:" + id,
                title,
                category,
                area,
                source,
                thumb,
                4, // TheMealDB does not include a formal yield field; 4 servings is the standard default.
                Math.max(5, Math.min(20, ingredients.size())),
                Math.max(10, estimatedCookMins),
                ingredients,
                steps,
                "TheMealDB (API v1)");
    }

    private static List<RecipeStep> splitInstructions(String rawInstructions) {
        if (rawInstructions == null || rawInstructions.isBlank()) {
            return List.of();
        }
        String normalized = rawInstructions.replace("\r\n", "\n").replace("\r", "\n").trim();
        String[] paragraphs = normalized.split("\\n+");
        List<String> rawSteps = new ArrayList<>();
        for (String p : paragraphs) {
            String clean = p.trim().replaceFirst("^(?:step\\s+)?\\d+[.)\\-:]\\s*", "");
            if (clean.length() < 4) {
                continue;
            }
            if (paragraphs.length == 1 && clean.length() > 220) {
                for (String sentence : clean.split("(?<=[.!?])\\s+(?=[A-Z])")) {
                    String s = sentence.trim();
                    if (s.length() >= 8) {
                        rawSteps.add(s);
                    }
                }
            } else {
                rawSteps.add(clean);
            }
        }

        List<RecipeStep> steps = new ArrayList<>();
        for (int i = 0; i < rawSteps.size(); i++) {
            steps.add(RecipeStep.fromInstruction(i + 1, rawSteps.get(i)));
        }
        return steps;
    }

    private void saveQuietly(String cacheKey, List<Recipe> recipes) {
        try {
            cacheStore.put(cacheKey, new SearchCachePayload(recipes), CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping TheMealDB cache write: " + ex.getMessage(), ex);
        }
    }

    private static String getString(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return "";
        }
        return obj.get(field).getAsString().trim();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
