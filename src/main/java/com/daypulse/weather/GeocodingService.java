package com.daypulse.weather;

import com.daypulse.core.CityLocation;
import com.daypulse.net.HttpGateway;
import com.daypulse.net.HttpResponseData;
import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Queries Open-Meteo Geocoding API with preset fallback when offline.
 */
public class GeocodingService {

    private static final String SEARCH_TEMPLATE =
            "https://geocoding-api.open-meteo.com/v1/search?name=%s&count=6&language=en&format=json";

    private final HttpGateway http;

    public GeocodingService(HttpGateway http) {
        this.http = http;
    }

    public List<CityLocation> search(String query) throws NetworkUnavailableException, ParseFailedException {
        if (query == null || query.trim().length() < 2) {
            return CityLocation.PRESETS;
        }
        String encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
        HttpResponseData response = http.get(String.format(Locale.ROOT, SEARCH_TEMPLATE, encoded));
        if (!response.isSuccess()) {
            throw new NetworkUnavailableException("Geocoding returned HTTP " + response.statusCode());
        }
        return OpenMeteoAdapter.parseGeocoding(response.body());
    }

    public List<CityLocation> filterPresets(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return CityLocation.PRESETS;
        }
        return CityLocation.PRESETS.stream()
                .filter(c -> c.displayLabel().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }
}
