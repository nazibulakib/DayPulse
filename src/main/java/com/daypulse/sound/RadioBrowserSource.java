package com.daypulse.sound;

import com.daypulse.data.CacheEntry;
import com.daypulse.data.CacheStore;
import com.daypulse.data.Vault;
import com.daypulse.net.HttpGateway;
import com.daypulse.net.HttpResponseData;
import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;
import com.daypulse.util.VaultException;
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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link MusicSource} backed by the Radio Browser API.
 * Discovers mirrors via {@code all.api.radio-browser.info}, filters to JavaFX-playable codecs,
 * caches search results (15m TTL with stale fallback), and registers station clicks politely.
 */
public class RadioBrowserSource implements MusicSource {

    private static final Logger LOG = Logger.getLogger(RadioBrowserSource.class.getName());
    private static final List<String> FALLBACK_HOSTS = List.of(
            "https://de1.api.radio-browser.info",
            "https://nl1.api.radio-browser.info",
            "https://fi1.api.radio-browser.info");
    private static final Set<String> PLAYABLE_CODECS = Set.of("MP3", "AAC", "AAC+", "MP4", "M4A");
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    public record StationCachePayload(List<RadioStationTrack> stations) {
    }

    private final HttpGateway http;
    private final CacheStore<StationCachePayload> cacheStore;

    public RadioBrowserSource(HttpGateway http, Vault vault) {
        this.http = http;
        this.cacheStore = vault != null ? vault.cache("radio-browser", StationCachePayload.class) : null;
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
    public List<Track> browse(String query, String tag, String countryCode)
            throws NetworkUnavailableException, ParseFailedException {
        String cacheKey = buildCacheKey(query, tag, countryCode);
        if (cacheStore != null) {
            Optional<CacheEntry<StationCachePayload>> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh.isPresent()) {
                return List.copyOf(fresh.get().value().stations());
            }
        }

        String path = buildSearchPath(query, tag, countryCode, 30);
        try {
            HttpResponseData response = requestAcrossMirrors(path);
            List<RadioStationTrack> stations = parseStations(response.body());
            if (cacheStore != null) {
                saveQuietly(cacheKey, stations);
            }
            return List.copyOf(stations);
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                Optional<CacheEntry<StationCachePayload>> stale = cacheStore.getStale(cacheKey);
                if (stale.isPresent()) {
                    return List.copyOf(stale.get().value().stations());
                }
            }
            throw ex;
        }
    }

    /**
     * Sends a click-registration ping to Radio Browser when a station starts playing.
     */
    public void registerClickAsync(RadioStationTrack station) {
        if (station == null || station.getStationUuid().isBlank() || http.isSimulatedOffline()) {
            return;
        }
        Thread t = new Thread(() -> {
            try {
                requestAcrossMirrors("/json/url/" + encode(station.getStationUuid()));
            } catch (Exception ex) {
                LOG.log(Level.FINE, "Radio click registration skipped: " + ex.getMessage());
            }
        }, "daypulse-radio-click");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Parses Radio Browser station JSON and keeps only JavaFX-playable HTTP/HTTPS streams.
     */
    public static List<RadioStationTrack> parseStations(String json) throws ParseFailedException {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) {
                throw new ParseFailedException("Unexpected Radio Browser response format.");
            }
            JsonArray arr = root.getAsJsonArray();
            List<RadioStationTrack> out = new ArrayList<>(arr.size());
            for (JsonElement elem : arr) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String uuid = optString(obj, "stationuuid", "");
                String name = optString(obj, "name", "").trim();
                String resolvedUrl = optString(obj, "url_resolved", "");
                if (resolvedUrl.isBlank()) {
                    resolvedUrl = optString(obj, "url", "");
                }
                String codec = optString(obj, "codec", "").toUpperCase(Locale.ROOT);
                int hls = obj.has("hls") && !obj.get("hls").isJsonNull() ? obj.get("hls").getAsInt() : 0;

                if (uuid.isBlank() || name.isBlank() || !isHttpUrl(resolvedUrl) || !isPlayableCodec(codec, hls)) {
                    continue;
                }
                String cc = optString(obj, "countrycode", "");
                int bitrate = obj.has("bitrate") && !obj.get("bitrate").isJsonNull() ? obj.get("bitrate").getAsInt() : 0;
                String tags = optString(obj, "tags", "");
                String favicon = optString(obj, "favicon", "");
                out.add(new RadioStationTrack(uuid, name, cc, codec, bitrate, tags, favicon, resolvedUrl));
            }
            return List.copyOf(out);
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Could not parse Radio Browser station list.", ex);
        }
    }

    public static boolean isPlayableCodec(String codec, int hlsFlag) {
        if (hlsFlag == 1) {
            return true;
        }
        if (codec == null || codec.isBlank()) {
            return false;
        }
        String norm = codec.trim().toUpperCase(Locale.ROOT);
        return PLAYABLE_CODECS.contains(norm);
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
        throw lastErr != null ? lastErr : new NetworkUnavailableException("No reachable Radio Browser mirror.");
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

    private static String buildSearchPath(String query, String tag, String countryCode, int limit) {
        StringBuilder sb = new StringBuilder("/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=")
                .append(limit);
        if (query != null && !query.isBlank()) {
            sb.append("&name=").append(encode(query.trim()));
        }
        if (tag != null && !tag.isBlank()) {
            sb.append("&tag=").append(encode(tag.trim().toLowerCase(Locale.ROOT)));
        }
        if (countryCode != null && !countryCode.isBlank()) {
            sb.append("&countrycode=").append(encode(countryCode.trim().toUpperCase(Locale.ROOT)));
        }
        return sb.toString();
    }

    private static String buildCacheKey(String query, String tag, String countryCode) {
        return (query == null ? "" : query.trim().toLowerCase(Locale.ROOT)) + "|"
                + (tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT)) + "|"
                + (countryCode == null ? "" : countryCode.trim().toUpperCase(Locale.ROOT));
    }

    private void saveQuietly(String key, List<RadioStationTrack> stations) {
        try {
            cacheStore.put(key, new StationCachePayload(stations), CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Could not cache radio search results", ex);
        }
    }

    private static boolean isHttpUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static String optString(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        return obj.get(key).getAsString();
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
