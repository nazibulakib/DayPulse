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

import java.net.InetAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.StationSource;
import com.daypulse.logic.StationFilter;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;

/**
 * Live {@link StationSource} backed by the public Radio Browser directory API.
 * Discovers mirrors via {@code all.api.radio-browser.info}, identifies requests cleanly via
 * DayPulse's descriptive User-Agent, applies codec/HTTPS/bitrate filters and mirror dedupe,
 * caches responses for 15 minutes with stale offline fallback, and registers station clicks per API etiquette.
 */
public class RadioBrowserSource implements StationSource {

    private static final Logger LOG = Logger.getLogger(RadioBrowserSource.class.getName());
    private static final List<String> FALLBACK_HOSTS = List.of(
            "https://de1.api.radio-browser.info",
            "https://nl1.api.radio-browser.info",
            "https://fi1.api.radio-browser.info");
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    public record StationCachePayload(List<Station> stations) {
    }

    private final HttpGateway http;
    private final CacheStore<StationCachePayload> cacheStore;

    public RadioBrowserSource(HttpGateway http, Vault vault) {
        this.http = http;
        if (vault != null) {
            this.cacheStore = vault.cache("radio-browser", StationCachePayload.class);
        } else {
            this.cacheStore = null;
        }
    }

    @Override
    public String getSourceName() {
        return "Radio Browser";
    }

    @Override
    public boolean worksOffline() {
        return false;
    }

    @Override
    public List<Station> fetchStations(StationQuery query)
            throws NetworkUnavailableException, ParseFailedException {
        StationQuery q = query;
        if (q == null) {
            q = StationQuery.all(true);
        }
        String cacheKey = buildCacheKey(q);

        if (cacheStore != null && !http.isSimulatedOffline()) {
            CacheEntry<StationCachePayload> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh != null) {
                return StationFilter.apply(fresh.value().stations(), q);
            }
        }

        String path = buildSearchPath(q);
        try {
            HttpResponseData response = requestAcrossMirrors(path);
            List<Station> raw = parseStations(response.body());
            List<Station> filtered = StationFilter.apply(raw, q);
            if (cacheStore != null && !raw.isEmpty()) {
                saveQuietly(cacheKey, raw);
            }
            return filtered;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<StationCachePayload> stale = cacheStore.getStale(cacheKey);
                if (stale != null) {
                    return StationFilter.apply(stale.value().stations(), q);
                }
            }
            throw ex;
        }
    }

    /**
     * Returns cached station lists when offline so previously browsed results stay accessible.
     */
    public List<Station> loadCachedOnly(StationQuery query) {
        if (cacheStore == null) {
            return List.of();
        }
        StationQuery q = query;
        if (q == null) {
            q = StationQuery.all(false);
        }
        CacheEntry<StationCachePayload> stale = cacheStore.getStale(buildCacheKey(q));
        if (stale != null) {
            return StationFilter.apply(stale.value().stations(), q);
        }
        return List.of();
    }

    /**
     * Fetches popular facet names (tags, countries, or languages) for filter dropdowns.
     */
    public List<String> fetchTopFacetNames(String endpointPath, int limit, List<String> fallback) {
        if (http.isSimulatedOffline()) {
            return fallback;
        }
        try {
            HttpResponseData resp = requestAcrossMirrors(
                    endpointPath + "?hidebroken=true&order=stationcount&reverse=true&limit=" + limit);
            JsonElement root = JsonParser.parseString(resp.body());
            if (!root.isJsonArray()) {
                return fallback;
            }
            Set<String> names = new LinkedHashSet<>();
            for (JsonElement elem : root.getAsJsonArray()) {
                if (elem.isJsonObject()) {
                    String name = optString(elem.getAsJsonObject(), "name", "");
                    if (!name.isBlank()) {
                        names.add(name.trim());
                    }
                }
            }
            if (names.isEmpty()) {
                return fallback;
            }
            return List.copyOf(names);
        } catch (Exception ex) {
            LOG.log(Level.FINE, "Facet fetch fell back for " + endpointPath + ": " + ex.getMessage());
            return fallback;
        }
    }

    /**
     * Sends the click-registration request ({@code GET /json/url/{stationuuid}}) per Radio Browser API etiquette.
     */
    public void registerClickAsync(Station station) {
        if (station == null || station.uuid().isBlank() || http.isSimulatedOffline()) {
            return;
        }
        if (station.uuid().startsWith("curated-") || station.uuid().startsWith("fake-")) {
            return;
        }
        final String stationUuid = station.uuid();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    requestAcrossMirrors("/json/url/" + encode(stationUuid));
                } catch (Exception ex) {
                    LOG.log(Level.FINE, "Radio click registration skipped: " + ex.getMessage());
                }
            }
        }, "daypulse-radio-click");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Parses Radio Browser station array JSON into immutable {@link Station} records,
     * tolerating missing, null, or inconsistently typed optional fields cleanly.
     */
    public static List<Station> parseStations(String json) throws ParseFailedException {
        if (json == null || json.isBlank()) {
            throw new ParseFailedException("Empty Radio Browser response.");
        }
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) {
                throw new ParseFailedException("Unexpected Radio Browser response format.");
            }
            JsonArray arr = root.getAsJsonArray();
            List<Station> out = new ArrayList<>(arr.size());
            for (JsonElement elem : arr) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String uuid = optString(obj, "stationuuid", "");
                String name = optString(obj, "name", "").trim();
                String rawUrl = optString(obj, "url", "");
                String resolvedUrl = optString(obj, "url_resolved", "");
                String streamUrl = rawUrl;
                if (!resolvedUrl.isBlank()) {
                    streamUrl = resolvedUrl;
                }

                if (name.isBlank() || !StationFilter.isPlayableHttpUrl(streamUrl)) {
                    continue;
                }
                int hls = optInt(obj, "hls", 0);
                String codec = optString(obj, "codec", "").toUpperCase(Locale.ROOT);
                if (hls == 1 && (codec.isBlank() || "UNKNOWN".equals(codec))) {
                    codec = "HLS";
                }
                if (!StationFilter.isPlayableCodec(codec, hls)) {
                    continue;
                }

                String country = optString(obj, "country", "");
                if (country.isBlank()) {
                    country = optString(obj, "countrycode", "");
                }
                String language = optString(obj, "language", "");
                String tags = optString(obj, "tags", "");
                String favicon = optString(obj, "favicon", "");
                int bitrate = optInt(obj, "bitrate", 0);
                int votes = optInt(obj, "votes", 0);
                boolean https = streamUrl.toLowerCase(Locale.ROOT).startsWith("https://");

                String stationUuid = uuid;
                if (stationUuid.isBlank()) {
                    stationUuid = "rb-" + Math.abs(streamUrl.hashCode());
                }
                out.add(new Station(
                        stationUuid,
                        name,
                        rawUrl,
                        resolvedUrl,
                        favicon,
                        country,
                        language,
                        tags,
                        codec,
                        bitrate,
                        votes,
                        https));
            }
            return List.copyOf(out);
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Radio Browser station list.", ex);
        }
    }

    private HttpResponseData requestAcrossMirrors(String path)
            throws NetworkUnavailableException, ParseFailedException {
        List<String> mirrors = discoverMirrors();
        NetworkUnavailableException lastErr = null;
        for (String base : mirrors) {
            try {
                HttpResponseData resp = http.get(base + path);
                if (resp.isSuccess()) {
                    return resp;
                }
                lastErr = new NetworkUnavailableException("Radio Browser mirror returned HTTP " + resp.statusCode());
            } catch (NetworkUnavailableException ex) {
                lastErr = ex;
            }
        }
        if (lastErr != null) {
            throw lastErr;
        }
        throw new NetworkUnavailableException("No reachable Radio Browser mirror.");
    }

    private List<String> discoverMirrors() {
        List<String> hosts = new ArrayList<>();
        try {
            InetAddress[] addrs = InetAddress.getAllByName("all.api.radio-browser.info");
            for (InetAddress addr : addrs) {
                String canonical = addr.getCanonicalHostName();
                if (canonical != null && canonical.endsWith(".api.radio-browser.info")) {
                    String url = "https://" + canonical;
                    if (!hosts.contains(url)) {
                        hosts.add(url);
                    }
                }
            }
        } catch (Exception ex) {
            LOG.log(Level.FINE, "Radio Browser DNS discovery fell back to known mirrors: " + ex.getMessage());
        }
        Collections.shuffle(hosts);
        for (String fallback : FALLBACK_HOSTS) {
            if (!hosts.contains(fallback)) {
                hosts.add(fallback);
            }
        }
        return hosts;
    }

    static String buildSearchPath(StationQuery q) {
        String order = q.sort().getRadioBrowserOrder();
        StringBuilder sb = new StringBuilder("/json/stations/search?hidebroken=true&reverse=true&order=")
                .append(order)
                .append("&limit=").append(Math.max(40, q.limit()));
        if (!q.searchText().isBlank()) {
            sb.append("&name=").append(encode(q.searchText()));
        }
        if (!q.tag().isBlank()) {
            sb.append("&tag=").append(encode(q.tag().toLowerCase(Locale.ROOT)));
        }
        if (!q.country().isBlank()) {
            if (q.country().length() == 2) {
                sb.append("&countrycode=").append(encode(q.country().toUpperCase(Locale.ROOT)));
            } else {
                sb.append("&country=").append(encode(q.country()));
            }
        }
        if (!q.language().isBlank()) {
            sb.append("&language=").append(encode(q.language().toLowerCase(Locale.ROOT)));
        }
        return sb.toString();
    }

    private static String buildCacheKey(StationQuery q) {
        return q.searchText().toLowerCase(Locale.ROOT) + "|"
                + q.tag().toLowerCase(Locale.ROOT) + "|"
                + q.country().toLowerCase(Locale.ROOT) + "|"
                + q.language().toLowerCase(Locale.ROOT) + "|"
                + q.sort().name();
    }

    private void saveQuietly(String key, List<Station> stations) {
        try {
            cacheStore.put(key, new StationCachePayload(stations), CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Could not cache radio search results", ex);
        }
    }

    private static String optString(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static int optInt(JsonObject obj, String key, int fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ex) {
            try {
                String raw = obj.get(key).getAsString().trim();
                if (raw.isEmpty()) {
                    return fallback;
                }
                return Integer.parseInt(raw);
            } catch (Exception ignored) {
                return fallback;
            }
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
