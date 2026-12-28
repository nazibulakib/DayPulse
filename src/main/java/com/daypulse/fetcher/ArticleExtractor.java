package com.daypulse.fetcher;

import com.daypulse.model.CacheEntry;
import com.daypulse.io.CacheStore;
import com.daypulse.io.Vault;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.exception.VaultException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.model.Article;

/**
 * Cleanly extracts readable news/editorial articles from URLs or HTML strings.
 * Prefers schema.org {@code NewsArticle}/{@code Article} JSON-LD + {@code <article>} + Open Graph meta tags,
 * falls back to a paragraph-density container scorer, strips navigation/ads/comments,
 * and rejects paywalled or bot-gated pages clearly without bypassing access controls.
 */
public class ArticleExtractor {

    private static final Logger LOG = Logger.getLogger(ArticleExtractor.class.getName());
    private static final Duration CACHE_TTL = Duration.ofHours(24);
    private static final Set<String> BOILERPLATE_PREFIXES = Set.of(
            "share this", "follow us", "sign up for", "subscribe to", "read more:",
            "advertisement", "sponsored content", "cookie policy");

    private final HttpGateway http;
    private final CacheStore<Article> cacheStore;

    public ArticleExtractor(HttpGateway http, Vault vault) {
        this.http = http;
        if (vault != null) {
            this.cacheStore = vault.cache("articles", Article.class);
        } else {
            this.cacheStore = null;
        }
    }

    public Article fetchAndExtract(String url) throws NetworkUnavailableException, ParseFailedException {
        if (url == null || url.isBlank()) {
            throw new ParseFailedException("Enter an article URL starting with https:// or http://");
        }
        String trimmed = url.trim();
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith("http://")
                && !trimmed.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw new ParseFailedException("Enter a valid http:// or https:// article URL.");
        }

        if (cacheStore != null) {
            CacheEntry<Article> fresh = cacheStore.getIfFresh(trimmed);
            if (fresh != null) {
                return fresh.value();
            }
        }

        try {
            HttpResponseData response = http.get(trimmed);
            int status = response.statusCode();
            if (status == 401 || status == 402 || status == 403 || status == 429) {
                throw new ParseFailedException("Access gated on this site (HTTP " + status
                        + ") — VeriRead never bypasses paywalls or anti-bot protections.");
            }
            if (status == 404) {
                throw new ParseFailedException("Article page not found (HTTP 404).");
            }
            if (status < 200 || status >= 400) {
                throw new NetworkUnavailableException("Article host returned HTTP " + status);
            }
            Article article = parseHtml(trimmed, response.body());
            if (cacheStore != null) {
                saveQuietly(trimmed, article);
            }
            return article;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<Article> stale = cacheStore.getStale(trimmed);
                if (stale != null) {
                    return stale.value();
                }
            }
            throw ex;
        }
    }

    /**
     * Parses HTML into a clean {@link Article} without touching any WebView or browser state.
     */
    public Article parseHtml(String url, String html) throws ParseFailedException {
        if (html == null || html.isBlank()) {
            throw new ParseFailedException("Article page returned an empty response.");
        }
        Document doc = Jsoup.parse(html, url);
        detectPaywallOrBotGate(doc, html);

        JsonObject jsonLdArticle = findNewsArticleJsonLd(doc);
        Element h1El = doc.selectFirst("h1");
        String h1Text = "";
        if (h1El != null) {
            h1Text = h1El.text();
        }
        String title = firstNonBlank(
                textValue(jsonLdArticle, "headline"),
                textValue(jsonLdArticle, "name"),
                doc.select("meta[property=og:title]").attr("content"),
                h1Text,
                doc.title());

        String byline = firstNonBlank(
                extractAuthorName(jsonLdArticle),
                doc.select("meta[name=author]").attr("content"),
                doc.select("meta[property=article:author]").attr("content"),
                doc.select("[rel=author], .byline, .author-name").text());

        String sourceName = firstNonBlank(
                extractPublisherName(jsonLdArticle),
                doc.select("meta[property=og:site_name]").attr("content"),
                extractHost(url));

        Element timeEl = doc.selectFirst("time");
        String timeText = "";
        if (timeEl != null) {
            timeText = timeEl.text();
        }
        String publishedLabel = firstNonBlank(
                textValue(jsonLdArticle, "datePublished"),
                doc.select("meta[property=article:published_time]").attr("content"),
                timeText);
        if (publishedLabel.length() > 16) {
            publishedLabel = publishedLabel.substring(0, 10);
        }

        // Remove nav, chrome, ads, popups, and comments before body extraction
        doc.select("nav, aside, footer, header, script, style, noscript, iframe, form, "
                + ".ad, .ads, .advertisement, .promo, .popup, .modal, .newsletter, "
                + ".comments, #comments, [role=banner], [role=navigation], [role=complementary]").remove();

        Element contentContainer = selectPrimaryContainer(doc);
        List<String> paragraphs = new ArrayList<>();
        int linkCount = 0;

        if (contentContainer != null) {
            paragraphs = extractCleanParagraphs(contentContainer);
            linkCount = contentContainer.select("a[href]").size();
        }

        // Fallback to JSON-LD articleBody if semantic HTML paragraphs were sparse
        if (paragraphs.size() < 2 && jsonLdArticle != null) {
            String ldBody = textValue(jsonLdArticle, "articleBody");
            if (!ldBody.isBlank()) {
                List<String> ldParas = new ArrayList<>();
                for (String p : Jsoup.parse(ldBody).text().split("(?<=\\.)\\s{2,}|\\r?\\n+")) {
                    String clean = p.replaceAll("\\s+", " ").trim();
                    if (clean.length() >= 30) {
                        ldParas.add(clean);
                    }
                }
                if (ldParas.size() > paragraphs.size()) {
                    paragraphs = ldParas;
                }
            }
        }

        String joined = String.join("\n\n", paragraphs);
        int words = 0;
        if (!joined.isBlank()) {
            words = joined.trim().split("\\s+").length;
        }
        if (words < 20) {
            throw new ParseFailedException(
                    "Could not extract clean article text (page may require JavaScript, be a hub index, or require a subscription).");
        }

        return new Article(
                url,
                title,
                byline,
                sourceName,
                publishedLabel,
                paragraphs,
                joined,
                words,
                linkCount);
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
                    "This site requires interactive CAPTCHA or browser challenge checks.");
        }
        if (bodyLower.contains("\"isaccessibleforfree\":false")
                || bodyLower.contains("\"isaccessibleforfree\": false")
                || (bodyLower.contains("subscribe to continue reading")
                && doc.select("article p").size() < 3)) {
            throw new ParseFailedException(
                    "This article appears behind a subscription paywall.");
        }
    }

    private static Element selectPrimaryContainer(Document doc) {
        Elements articleTags = doc.select("article");
        Element bestArticle = scoreBestCandidate(articleTags);
        if (bestArticle != null && bestArticle.text().length() >= 180) {
            return bestArticle;
        }
        Elements mains = doc.select("main, [role=main], [itemprop=articleBody], .article-body, .story-body, .entry-content");
        Element bestMain = scoreBestCandidate(mains);
        if (bestMain != null && bestMain.text().length() >= 180) {
            return bestMain;
        }
        // Paragraph-density fallback across general containers
        Elements containers = doc.select("div, section");
        return scoreBestCandidate(containers);
    }

    private static Element scoreBestCandidate(Elements candidates) {
        Element best = null;
        double bestScore = 0.0;
        for (Element el : candidates) {
            Elements ps = el.select("> p, div > p");
            if (ps.isEmpty()) {
                ps = el.select("p");
            }
            int charSum = 0;
            for (Element p : ps) {
                int len = p.text().trim().length();
                if (len >= 35) {
                    charSum += len;
                }
            }
            if (charSum < 120) {
                continue;
            }
            int linkTextLen = 0;
            for (Element a : el.select("a")) {
                linkTextLen += a.text().length();
            }
            double linkRatio = Math.min(0.95, linkTextLen / (double) Math.max(1, el.text().length()));
            double score = charSum * (1.0 - linkRatio);
            if (score > bestScore) {
                bestScore = score;
                best = el;
            }
        }
        return best;
    }

    private static List<String> extractCleanParagraphs(Element container) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (Element p : container.select("p")) {
            String clean = p.text().replaceAll("\\s+", " ").trim();
            if (clean.length() < 30 || isBoilerplate(clean)) {
                continue;
            }
            if (seen.add(clean)) {
                out.add(clean);
            }
        }
        return out;
    }

    private static boolean isBoilerplate(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        for (String prefix : BOILERPLATE_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static JsonObject findNewsArticleJsonLd(Document doc) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            String raw = script.data();
            if (raw.isBlank()) {
                raw = script.html();
            }
            if (raw.isBlank()) {
                continue;
            }
            try {
                JsonElement root = JsonParser.parseString(raw.trim());
                JsonObject found = findArticleObject(root);
                if (found != null) {
                    return found;
                }
            } catch (Exception ignored) {
                // Skip invalid JSON-LD block safely.
            }
        }
        return null;
    }

    private static JsonObject findArticleObject(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                JsonObject found = findArticleObject(child);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        if (!el.isJsonObject()) {
            return null;
        }
        JsonObject obj = el.getAsJsonObject();
        if (isArticleType(obj.get("@type"))) {
            return obj;
        }
        if (obj.has("@graph")) {
            JsonObject g = findArticleObject(obj.get("@graph"));
            if (g != null) {
                return g;
            }
        }
        return null;
    }

    private static boolean isArticleType(JsonElement typeEl) {
        if (typeEl == null || typeEl.isJsonNull()) {
            return false;
        }
        if (typeEl.isJsonPrimitive()) {
            String t = typeEl.getAsString();
            return t.endsWith("NewsArticle") || t.endsWith("Article") || t.endsWith("BlogPosting");
        }
        if (typeEl.isJsonArray()) {
            for (JsonElement item : typeEl.getAsJsonArray()) {
                if (isArticleType(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String extractAuthorName(JsonObject article) {
        if (article == null || !article.has("author") || article.get("author").isJsonNull()) {
            return "";
        }
        JsonElement auth = article.get("author");
        if (auth.isJsonPrimitive()) {
            return auth.getAsString().trim();
        }
        if (auth.isJsonObject()) {
            return textValue(auth.getAsJsonObject(), "name");
        }
        if (auth.isJsonArray() && !auth.getAsJsonArray().isEmpty()) {
            JsonElement first = auth.getAsJsonArray().get(0);
            if (first.isJsonObject()) {
                return textValue(first.getAsJsonObject(), "name");
            }
            return first.getAsString().trim();
        }
        return "";
    }

    private static String extractPublisherName(JsonObject article) {
        if (article == null || !article.has("publisher") || !article.get("publisher").isJsonObject()) {
            return "";
        }
        return textValue(article.getAsJsonObject("publisher"), "name");
    }

    private static String textValue(JsonObject obj, String field) {
        if (obj == null || !obj.has(field) || obj.get(field).isJsonNull()) {
            return "";
        }
        JsonElement el = obj.get(field);
        if (el.isJsonPrimitive()) {
            return el.getAsString().trim();
        }
        return "";
    }

    private void saveQuietly(String url, Article article) {
        try {
            cacheStore.put(url, article, CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping article cache write: " + ex.getMessage(), ex);
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String extractHost(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) {
                return "Web";
            }
            return host.replaceFirst("^www\\.", "");
        } catch (Exception ex) {
            return "Web";
        }
    }
}
