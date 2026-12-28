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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.logic.EntityExtractor;
import com.daypulse.model.Article;

/**
 * Fetches concise Wikipedia context summaries via Wikimedia REST API v1
 * ({@code /api/rest_v1/page/summary/<title>}) using DayPulse's descriptive User-Agent
 * and 24-hour disk caching, handling standard, disambiguation, and 404 outcomes cleanly.
 */
public class WikipediaService {

    public enum SummaryStatus {
        STANDARD,
        DISAMBIGUATION,
        NOT_FOUND
    }

    public record WikiSummary(
            SummaryStatus status,
            String queryEntity,
            String title,
            String description,
            String extract,
            String thumbnailUrl,
            String pageUrl) {
    }

    private static final Logger LOG = Logger.getLogger(WikipediaService.class.getName());
    private static final String SUMMARY_BASE = "https://en.wikipedia.org/api/rest_v1/page/summary/";
    private static final Duration CACHE_TTL = Duration.ofHours(24);

    private final HttpGateway http;
    private final CacheStore<WikiSummary> cacheStore;

    public WikipediaService(HttpGateway http, Vault vault) {
        this.http = http;
        if (vault != null) {
            this.cacheStore = vault.cache("wikipedia", WikiSummary.class);
        } else {
            this.cacheStore = null;
        }
    }

    /**
     * Fetches up to {@code maxCards} context summaries sequentially per Wikimedia fair-use guidance.
     */
    public List<WikiSummary> fetchContextCards(Article article, int maxCards) {
        List<String> candidates = EntityExtractor.extractTopEntities(article, maxCards + 2);
        List<WikiSummary> results = new ArrayList<>();
        for (String entity : candidates) {
            if (results.size() >= maxCards) {
                break;
            }
            try {
                WikiSummary summary = lookupSummary(entity);
                if (summary.status() != SummaryStatus.NOT_FOUND) {
                    results.add(summary);
                }
            } catch (NetworkUnavailableException ex) {
                LOG.log(Level.FINE, "Wikipedia offline for entity '" + entity + "': " + ex.getMessage());
                break;
            } catch (ParseFailedException ex) {
                LOG.log(Level.FINE, "Skipping entity '" + entity + "': " + ex.getMessage());
            }
        }
        return List.copyOf(results);
    }

    public WikiSummary lookupSummary(String entityTitle)
            throws NetworkUnavailableException, ParseFailedException {
        if (entityTitle == null || entityTitle.isBlank()) {
            return notFound(entityTitle);
        }
        String normalized = entityTitle.trim().replace(' ', '_');
        String cacheKey = "wiki:" + normalized.toLowerCase(Locale.ROOT);
        if (cacheStore != null) {
            CacheEntry<WikiSummary> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh != null) {
                return fresh.value();
            }
        }

        String url = SUMMARY_BASE + encodePathSegment(normalized);
        try {
            HttpResponseData response = http.get(url);
            int status = response.statusCode();
            if (status == 404) {
                WikiSummary nf = notFound(entityTitle);
                saveQuietly(cacheKey, nf);
                return nf;
            }
            if (!response.isSuccess()) {
                throw new NetworkUnavailableException("Wikipedia HTTP " + status + " for '" + entityTitle + "'");
            }
            WikiSummary parsed = parseSummaryJson(entityTitle, response.body());
            saveQuietly(cacheKey, parsed);
            return parsed;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<WikiSummary> stale = cacheStore.getStale(cacheKey);
                if (stale != null) {
                    return stale.value();
                }
            }
            throw ex;
        }
    }

    public static WikiSummary parseSummaryJson(String queryEntity, String jsonBody) throws ParseFailedException {
        try {
            JsonElement rootEl = JsonParser.parseString(jsonBody);
            if (!rootEl.isJsonObject()) {
                throw new ParseFailedException("Unexpected Wikipedia JSON shape.");
            }
            JsonObject root = rootEl.getAsJsonObject();
            if (root.has("status") && root.get("status").getAsInt() == 404) {
                return notFound(queryEntity);
            }
            String type = getString(root, "type").toLowerCase(Locale.ROOT);
            SummaryStatus status = SummaryStatus.STANDARD;
            if ("disambiguation".equals(type)) {
                status = SummaryStatus.DISAMBIGUATION;
            }
            String title = getString(root, "title");
            String desc = getString(root, "description");
            String extract = getString(root, "extract");

            String thumbUrl = "";
            if (root.has("thumbnail") && root.get("thumbnail").isJsonObject()) {
                thumbUrl = getString(root.getAsJsonObject("thumbnail"), "source");
            }
            String pageUrl = "";
            if (root.has("content_urls") && root.get("content_urls").isJsonObject()) {
                JsonObject cu = root.getAsJsonObject("content_urls");
                if (cu.has("desktop") && cu.get("desktop").isJsonObject()) {
                    pageUrl = getString(cu.getAsJsonObject("desktop"), "page");
                }
            }
            if (pageUrl.isBlank() && !title.isBlank()) {
                pageUrl = "https://en.wikipedia.org/wiki/" + encodePathSegment(title.replace(' ', '_'));
            }
            return new WikiSummary(status, queryEntity, title, desc, extract, thumbUrl, pageUrl);
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Wikipedia summary JSON: " + ex.getMessage(), ex);
        }
    }

    private void saveQuietly(String key, WikiSummary summary) {
        if (cacheStore == null) {
            return;
        }
        try {
            cacheStore.put(key, summary, CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping Wikipedia cache write: " + ex.getMessage(), ex);
        }
    }

    private static WikiSummary notFound(String queryEntity) {
        String entity = "";
        if (queryEntity != null) {
            entity = queryEntity;
        }
        return new WikiSummary(SummaryStatus.NOT_FOUND, entity, "", "", "", "", "");
    }

    private static String getString(JsonObject obj, String field) {
        if (obj.has(field) && !obj.get(field).isJsonNull()) {
            return obj.get(field).getAsString().trim();
        }
        return "";
    }

    private static String encodePathSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
