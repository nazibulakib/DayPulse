package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
        String q = "";
        if (query != null) {
            q = query.trim().toLowerCase(Locale.ROOT);
        }
        if (q.isEmpty()) {
            return CityLocation.PRESETS;
        }
        List<CityLocation> matches = new ArrayList<>();
        for (int i = 0; i < CityLocation.PRESETS.size(); i++) {
            CityLocation city = CityLocation.PRESETS.get(i);
            if (city.displayLabel().toLowerCase(Locale.ROOT).contains(q)) {
                matches.add(city);
            }
        }
        return List.copyOf(matches);
    }
}
