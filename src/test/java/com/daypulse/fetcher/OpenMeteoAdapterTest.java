package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.AirQuality;
import com.daypulse.model.AqiCategory;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.WeatherSnapshot;

class OpenMeteoAdapterTest {

    @Test
    void parsesRealDhakaForecastAirQualityAndGeocodingFixtures() throws Exception {
        Instant fetched = Instant.parse("2026-12-05T14:15:00Z");
        String forecastJson = readFixture("/fixtures/openmeteo/forecast-dhaka.json");
        String aqJson = readFixture("/fixtures/openmeteo/air-quality-dhaka.json");
        String geoJson = readFixture("/fixtures/openmeteo/geocoding-dhaka.json");

        ForecastData forecast = OpenMeteoAdapter.parseForecast(forecastJson, fetched);
        assertEquals("Asia/Dhaka", forecast.timezoneId());
        assertEquals(21.7, forecast.currentTempCelsius(), 0.01);
        assertEquals(WeatherCondition.CLEAR, forecast.currentCondition());
        assertEquals(LocalTime.of(6, 26), forecast.sunrise());
        assertEquals(LocalTime.of(17, 11), forecast.sunset());
        assertEquals(48, forecast.hourly().size());

        AirQuality aq = OpenMeteoAdapter.parseAirQuality(aqJson, fetched);
        assertEquals(48, aq.hourly().size());
        assertEquals(77.5, aq.hourly().get(0).pm25(), 0.01);
        assertEquals(154, aq.hourly().get(0).usAqi());

        Clock fixedDhaka = Clock.fixed(fetched, ZoneId.of("Asia/Dhaka"));
        WeatherSnapshot snapshot = OpenMeteoAdapter.assembleSnapshot(
                CityLocation.DHAKA, forecast, aq, fixedDhaka, false);
        assertEquals(24, snapshot.next24Hours().size());
        assertEquals(157, snapshot.currentUsAqi());
        assertEquals(AqiCategory.UNHEALTHY, snapshot.aqiCategory());

        List<CityLocation> cities = OpenMeteoAdapter.parseGeocoding(geoJson);
        assertEquals(5, cities.size());
        assertEquals("Dhaka", cities.get(0).name());
        assertEquals("Asia/Dhaka", cities.get(0).zoneId());
    }

    @Test
    void handlesEmptyGeocodingResultsGracefully() throws Exception {
        List<CityLocation> empty = OpenMeteoAdapter.parseGeocoding("{\"generationtime_ms\":0.2}");
        assertTrue(empty.isEmpty());
    }

    private static String readFixture(String path) throws IOException {
        try (InputStream stream = OpenMeteoAdapterTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "Missing fixture: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
