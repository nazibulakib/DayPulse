package com.daypulse.fetcher;

import com.daypulse.exception.ParseFailedException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.daypulse.interfaces.StationSource;
import com.daypulse.logic.StationFilter;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;

/**
 * Bundled fallback {@link StationSource} backed by {@code /data/curated-stations.json}.
 * Every bundled stream URL was checked reachable against live audio headers prior to bundling.
 */
public class CuratedStationSource implements StationSource {

    public record CuratedCatalog(List<Station> stations, String verifiedOn) {
    }

    private static final String BUNDLED_RESOURCE = "/data/curated-stations.json";

    private final List<Station> curatedStations;
    private final String verifiedOn;

    public CuratedStationSource() {
        CuratedCatalog catalog = loadDefaultCatalog();
        this.curatedStations = catalog.stations();
        this.verifiedOn = catalog.verifiedOn();
    }

    public CuratedStationSource(InputStream stream) throws ParseFailedException {
        CuratedCatalog catalog = parseCatalog(stream);
        this.curatedStations = catalog.stations();
        this.verifiedOn = catalog.verifiedOn();
    }

    @Override
    public String getSourceName() {
        return "Curated Directory";
    }

    @Override
    public boolean worksOffline() {
        return true;
    }

    public String getVerifiedOn() {
        return verifiedOn;
    }

    public List<Station> getAllBundled() {
        return curatedStations;
    }

    @Override
    public List<Station> fetchStations(StationQuery query) {
        return StationFilter.apply(curatedStations, query);
    }

    private static CuratedCatalog loadDefaultCatalog() {
        try (InputStream is = CuratedStationSource.class.getResourceAsStream(BUNDLED_RESOURCE)) {
            if (is == null) {
                return new CuratedCatalog(List.of(), "");
            }
            return parseCatalog(is);
        } catch (Exception ex) {
            return new CuratedCatalog(List.of(), "");
        }
    }

    public static CuratedCatalog parseCatalog(InputStream stream) throws ParseFailedException {
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) {
                throw new ParseFailedException("Curated stations catalog must be a JSON array.");
            }
            JsonArray arr = root.getAsJsonArray();
            List<Station> list = new ArrayList<>(arr.size());
            String newestChecked = "";
            for (JsonElement elem : arr) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String uuid = optString(obj, "uuid");
                String name = optString(obj, "name");
                String url = optString(obj, "url");
                String resolved = optString(obj, "resolvedUrl");
                if (name.isBlank() || (resolved.isBlank() && url.isBlank())) {
                    continue;
                }
                String checked = optString(obj, "verifiedOn");
                if (checked.compareTo(newestChecked) > 0) {
                    newestChecked = checked;
                }
                String stationId = uuid;
                if (stationId.isBlank()) {
                    stationId = "curated-" + Math.abs(name.hashCode());
                }
                list.add(new Station(
                        stationId,
                        name,
                        url,
                        resolved,
                        optString(obj, "favicon"),
                        optString(obj, "country"),
                        optString(obj, "language"),
                        optString(obj, "tags"),
                        optString(obj, "codec").toUpperCase(Locale.ROOT),
                        optInt(obj, "bitrate", 0),
                        optInt(obj, "votes", 0),
                        optBoolean(obj, "https")));
            }
            return new CuratedCatalog(List.copyOf(list), newestChecked);
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ParseFailedException("Unable to parse curated stations catalog.", ex);
        }
    }

    private static String optString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        try {
            return obj.get(key).getAsString().trim();
        } catch (Exception ex) {
            return "";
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
                return Integer.parseInt(obj.get(key).getAsString().trim());
            } catch (Exception ignored) {
                return fallback;
            }
        }
    }

    private static boolean optBoolean(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return false;
        }
        try {
            return obj.get(key).getAsBoolean();
        } catch (Exception ex) {
            return false;
        }
    }
}
