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
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * HTTP client for Open Food Facts public nutrition search ({@code search.openfoodfacts.org/search})
 * and barcode lookup ({@code /api/v2/product/<code >.json}) using the required descriptive User-Agent
 * and ODbL attribution. Caches per-100g nutrition snapshots for 24 hours.
 */
public class OpenFoodFactsClient {

    public record ProductNutrition(
            String productName,
            double kcalPer100g,
            double proteinPer100g,
            double carbsPer100g,
            double fatPer100g,
            double fiberPer100g) {
    }

    private static final Logger LOG = Logger.getLogger(OpenFoodFactsClient.class.getName());
    private static final String SEARCH_URL = "https://search.openfoodfacts.org/search";
    private static final Duration CACHE_TTL = Duration.ofHours(24);

    private final HttpGateway http;
    private final CacheStore<ProductNutrition> cacheStore;

    public OpenFoodFactsClient(HttpGateway http, Vault vault) {
        this.http = http;
        if (vault != null) {
            this.cacheStore = vault.cache("openfoodfacts", ProductNutrition.class);
        } else {
            this.cacheStore = null;
        }
    }

    public ProductNutrition lookupByIngredientName(String ingredientName)
            throws NetworkUnavailableException, ParseFailedException {
        if (ingredientName == null || ingredientName.isBlank()) {
            return null;
        }
        String key = "q:" + ingredientName.trim().toLowerCase(Locale.ROOT);
        if (cacheStore != null) {
            CacheEntry<ProductNutrition> fresh = cacheStore.getIfFresh(key);
            if (fresh != null) {
                return fresh.value();
            }
        }
        String url = SEARCH_URL + "?q=" + encode(ingredientName.trim())
                + "&page_size=3&fields=code,product_name,product_name_en,nutriments";
        try {
            HttpResponseData response = http.get(url);
            if (!response.isSuccess()) {
                throw new NetworkUnavailableException("Open Food Facts HTTP " + response.statusCode());
            }
            ProductNutrition found = parseSearchResponse(response.body());
            if (found != null && cacheStore != null) {
                saveQuietly(key, found);
            }
            return found;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<ProductNutrition> stale = cacheStore.getStale(key);
                if (stale != null) {
                    return stale.value();
                }
            }
            throw ex;
        }
    }

    public static ProductNutrition parseSearchResponse(String jsonBody) throws ParseFailedException {
        try {
            JsonElement rootEl = JsonParser.parseString(jsonBody);
            if (!rootEl.isJsonObject()) {
                throw new ParseFailedException("Unexpected Open Food Facts response.");
            }
            JsonObject root = rootEl.getAsJsonObject();
            if (!root.has("hits") || !root.get("hits").isJsonArray()) {
                return null;
            }
            JsonArray hits = root.getAsJsonArray("hits");
            for (JsonElement el : hits) {
                if (!el.isJsonObject()) {
                    continue;
                }
                ProductNutrition mapped = extractProductNutrients(el.getAsJsonObject());
                if (mapped != null) {
                    return mapped;
                }
            }
            return null;
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Open Food Facts search JSON: " + ex.getMessage(), ex);
        }
    }

    public static ProductNutrition parseProductV2Response(String jsonBody) throws ParseFailedException {
        try {
            JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
            if (!root.has("product") || !root.get("product").isJsonObject()) {
                return null;
            }
            return extractProductNutrients(root.getAsJsonObject("product"));
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Open Food Facts product JSON: " + ex.getMessage(), ex);
        }
    }

    private static ProductNutrition extractProductNutrients(JsonObject product) {
        if (!product.has("nutriments") || !product.get("nutriments").isJsonObject()) {
            return null;
        }
        JsonObject nut = product.getAsJsonObject("nutriments");
        double kcal = getDouble(nut, "energy-kcal_100g", -1.0);
        if (kcal < 0) {
            double kj = getDouble(nut, "energy-kj_100g", -1.0);
            if (kj >= 0) {
                kcal = kj / 4.184;
            }
        }
        if (kcal < 0) {
            return null;
        }
        double protein = Math.max(0.0, getDouble(nut, "proteins_100g", 0.0));
        double carbs = Math.max(0.0, getDouble(nut, "carbohydrates_100g", 0.0));
        double fat = Math.max(0.0, getDouble(nut, "fat_100g", 0.0));
        double fiber = Math.max(0.0, getDouble(nut, "fiber_100g", 0.0));

        String name = getString(product, "product_name_en");
        if (name.isBlank()) {
            name = getString(product, "product_name");
        }
        if (name.isBlank()) {
            name = "Open Food Facts Item";
        }
        return new ProductNutrition(name, kcal, protein, carbs, fat, fiber);
    }

    private void saveQuietly(String key, ProductNutrition value) {
        try {
            cacheStore.put(key, value, CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping Open Food Facts cache write: " + ex.getMessage(), ex);
        }
    }

    private static double getDouble(JsonObject obj, String key, double fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsDouble();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String getString(JsonObject obj, String key) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString().trim();
        }
        return "";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
