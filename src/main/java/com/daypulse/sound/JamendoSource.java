package com.daypulse.sound;

import com.daypulse.data.CacheEntry;
import com.daypulse.data.CacheStore;
import com.daypulse.data.SecretsStore;
import com.daypulse.data.Vault;
import com.daypulse.net.HttpGateway;
import com.daypulse.net.HttpResponseData;
import com.daypulse.util.MissingClientIdException;
import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;
import com.daypulse.util.VaultException;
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
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link MusicSource} backed by the Jamendo API v3.0 ({@code /v3.0/tracks/}).
 * Requires a user-supplied free read-only Client ID stored locally in
 * {@code ~/.daypulse/secrets.json} or {@code DAYPULSE_JAMENDO_CLIENT_ID}.
 * Surfaces Creative Commons attribution and never caches or stores audio streams to disk.
 */
public class JamendoSource implements MusicSource {

    public enum JamendoSort {
        POPULAR("popularity_week", "Popular"),
        NEWEST("releasedate_desc", "New");

        private final String apiOrder;
        private final String displayLabel;

        JamendoSort(String apiOrder, String displayLabel) {
            this.apiOrder = apiOrder;
            this.displayLabel = displayLabel;
        }

        public String getApiOrder() {
            return apiOrder;
        }

        public String getDisplayLabel() {
            return displayLabel;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public record TrackCachePayload(List<PlayerStateStore.TrackEntry> entries) {
    }

    private static final Logger LOG = Logger.getLogger(JamendoSource.class.getName());
    private static final String BASE_URL = "https://api.jamendo.com/v3.0/tracks/";
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    private final HttpGateway http;
    private final SecretsStore secretsStore;
    private final CacheStore<TrackCachePayload> cacheStore;

    public JamendoSource(HttpGateway http, SecretsStore secretsStore, Vault vault) {
        this.http = http;
        this.secretsStore = secretsStore;
        this.cacheStore = vault != null ? vault.cache("jamendo", TrackCachePayload.class) : null;
    }

    @Override
    public String getSourceName() {
        return "Jamendo CC";
    }

    @Override
    public boolean worksOffline() {
        return false;
    }

    public boolean hasClientId() {
        return secretsStore != null && secretsStore.getJamendoClientId().isPresent();
    }

    @Override
    public List<Track> browse(String query, String tag, String countryOrSort)
            throws NetworkUnavailableException, ParseFailedException {
        JamendoSort sort = "newest".equalsIgnoreCase(countryOrSort)
                || JamendoSort.NEWEST.getApiOrder().equalsIgnoreCase(countryOrSort)
                ? JamendoSort.NEWEST
                : JamendoSort.POPULAR;
        try {
            return search(query, tag, sort);
        } catch (MissingClientIdException ex) {
            throw new ParseFailedException(ex.getMessage(), ex);
        }
    }

    /**
     * Queries Jamendo v3.0 Creative Commons tracks with mood tag, search text, and sort order.
     */
    public List<Track> search(String query, String moodTag, JamendoSort sort)
            throws MissingClientIdException, NetworkUnavailableException, ParseFailedException {
        Optional<String> clientIdOpt = secretsStore != null
                ? secretsStore.getJamendoClientId()
                : Optional.empty();
        if (clientIdOpt.isEmpty()) {
            throw new MissingClientIdException(
                    "Jamendo",
                    "Optional Jamendo Client ID is not configured. Add it in Settings or ~/.daypulse/secrets.json.");
        }

        JamendoSort effectiveSort = sort == null ? JamendoSort.POPULAR : sort;
        String cacheKey = buildCacheKey(query, moodTag, effectiveSort);
        if (cacheStore != null) {
            Optional<CacheEntry<TrackCachePayload>> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh.isPresent()) {
                return PlayerStateStore.restoreTracks(fresh.get().value().entries());
            }
        }

        String requestUrl = buildRequestUrl(clientIdOpt.get(), query, moodTag, effectiveSort, 25);
        try {
            HttpResponseData response = http.get(requestUrl);
            if (!response.isSuccess()) {
                throw new NetworkUnavailableException("Jamendo HTTP " + response.statusCode());
            }
            List<RemoteTrack> tracks = parseTracks(response.body());
            if (cacheStore != null) {
                saveQuietly(cacheKey, tracks);
            }
            return List.copyOf(tracks);
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                Optional<CacheEntry<TrackCachePayload>> stale = cacheStore.getStale(cacheKey);
                if (stale.isPresent()) {
                    return PlayerStateStore.restoreTracks(stale.get().value().entries());
                }
            }
            throw ex;
        }
    }

    static String buildRequestUrl(String clientId, String query, String moodTag, JamendoSort sort, int limit) {
        StringBuilder url = new StringBuilder(BASE_URL)
                .append("?client_id=").append(encode(clientId))
                .append("&format=json")
                .append("&audioformat=mp32")
                .append("&include=licenses")
                .append("&limit=").append(Math.max(1, Math.min(50, limit)))
                .append("&order=").append(sort.getApiOrder());
        if (query != null && !query.isBlank()) {
            url.append("&search=").append(encode(query.trim()));
        }
        if (moodTag != null && !moodTag.isBlank()) {
            url.append("&fuzzytags=").append(encode(normalizeTag(moodTag)));
        }
        return url.toString();
    }

    public static List<RemoteTrack> parseTracks(String jsonBody) throws ParseFailedException {
        try {
            JsonElement rootEl = JsonParser.parseString(jsonBody);
            if (!rootEl.isJsonObject()) {
                throw new ParseFailedException("Unexpected Jamendo response shape.");
            }
            JsonObject root = rootEl.getAsJsonObject();
            validateHeaders(root);
            if (!root.has("results") || !root.get("results").isJsonArray()) {
                return List.of();
            }
            JsonArray arr = root.getAsJsonArray("results");
            List<RemoteTrack> tracks = new ArrayList<>();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                RemoteTrack track = parseSingleTrack(el.getAsJsonObject());
                if (track != null) {
                    tracks.add(track);
                }
            }
            return tracks;
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Jamendo JSON: " + ex.getMessage(), ex);
        }
    }

    private static void validateHeaders(JsonObject root) throws ParseFailedException {
        if (!root.has("headers") || !root.get("headers").isJsonObject()) {
            return;
        }
        JsonObject headers = root.getAsJsonObject("headers");
        String status = getString(headers, "status");
        int code = getInt(headers, "code", 0);
        if (!"success".equalsIgnoreCase(status) || code != 0) {
            String apiMsg = getString(headers, "error_message");
            String hint = (code == 5 || code == 11)
                    ? " Check or regenerate your Jamendo Client ID in Settings."
                    : "";
            String detail = apiMsg.isBlank() ? ("status=" + status) : apiMsg;
            throw new ParseFailedException("Jamendo API error (code " + code + "): " + detail + hint);
        }
    }

    private static RemoteTrack parseSingleTrack(JsonObject obj) {
        String id = getString(obj, "id");
        String streamUrl = getString(obj, "audio");
        if (id.isBlank() || !isHttpUrl(streamUrl)) {
            return null;
        }
        String title = getString(obj, "name");
        String artist = getString(obj, "artist_name");
        String album = getString(obj, "album_name");
        String artworkUri = getString(obj, "album_image");
        if (!isHttpUrl(artworkUri)) {
            artworkUri = getString(obj, "image");
        }
        long durationSec = getLong(obj, "duration", 0L);
        long durationMs = durationSec > 0 ? durationSec * 1000L : -1L;
        String licenseLabel = formatLicenseLabel(getString(obj, "license_ccurl"));

        return new RemoteTrack(
                "jamendo:" + id,
                title,
                artist,
                album,
                isHttpUrl(artworkUri) ? artworkUri : "",
                streamUrl,
                durationMs,
                "Jamendo",
                licenseLabel);
    }

    /**
     * Converts a Creative Commons URL such as
     * {@code https://creativecommons.org/licenses/by-nc-nd/3.0/} into {@code CC BY-NC-ND 3.0}.
     */
    public static String formatLicenseLabel(String ccUrl) {
        if (ccUrl == null || ccUrl.isBlank()) {
            return "Creative Commons";
        }
        String lower = ccUrl.toLowerCase(Locale.ROOT);
        if (lower.contains("/publicdomain/zero/")) {
            return "CC0 1.0 Public Domain";
        }
        int marker = lower.indexOf("/licenses/");
        if (marker < 0) {
            return "Creative Commons";
        }
        String tail = lower.substring(marker + "/licenses/".length());
        String[] parts = tail.split("/");
        if (parts.length >= 2 && !parts[0].isBlank()) {
            return "CC " + parts[0].toUpperCase(Locale.ROOT) + " " + parts[1];
        }
        if (parts.length >= 1 && !parts[0].isBlank()) {
            return "CC " + parts[0].toUpperCase(Locale.ROOT);
        }
        return "Creative Commons";
    }

    private void saveQuietly(String cacheKey, List<RemoteTrack> tracks) {
        try {
            List<PlayerStateStore.TrackEntry> entries = tracks.stream()
                    .map(PlayerStateStore.TrackEntry::fromTrack)
                    .toList();
            cacheStore.put(cacheKey, new TrackCachePayload(entries), CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping Jamendo cache write: " + ex.getMessage(), ex);
        }
    }

    private static String buildCacheKey(String query, String moodTag, JamendoSort sort) {
        return (query == null ? "" : query.trim().toLowerCase(Locale.ROOT))
                + "|" + (moodTag == null ? "" : normalizeTag(moodTag))
                + "|" + sort.getApiOrder();
    }

    private static String normalizeTag(String tag) {
        String lower = tag.trim().toLowerCase(Locale.ROOT);
        if ("rainy day".equals(lower)) {
            return "lofi";
        }
        return lower.replace(' ', '+');
    }

    private static boolean isHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static String getString(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return "";
        }
        return obj.get(field).getAsString().trim();
    }

    private static int getInt(JsonObject obj, String field, int fallback) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(field).getAsInt();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static long getLong(JsonObject obj, String field, long fallback) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(field).getAsLong();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
