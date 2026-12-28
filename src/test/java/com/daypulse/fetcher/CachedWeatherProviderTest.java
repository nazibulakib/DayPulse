package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.exception.NetworkUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.AirQuality;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.WeatherSnapshot;

class CachedWeatherProviderTest {

    @TempDir
    Path tempDir;

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant initial) {
            this.now = initial;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void respectsSeparateForecastAndAqiTtlsAndFallsBackToStaleCacheOffline() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T06:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeWeatherProvider fake = new FakeWeatherProvider(clock)
                .withData(sampleForecast(clock.instant()), sampleAirQuality(clock.instant()));

        CachedWeatherProvider cached = new CachedWeatherProvider(fake, vault, clock);

        WeatherSnapshot first = cached.fetchSnapshot(CityLocation.DHAKA);
        assertFalse(first.fromCache());
        assertEquals(1, fake.getForecastCalls());
        assertEquals(1, fake.getAirQualityCalls());

        // t + 10m: both caches still fresh
        clock.advance(Duration.ofMinutes(10));
        WeatherSnapshot hit = cached.fetchSnapshot(CityLocation.DHAKA);
        assertFalse(hit.fromCache());
        assertEquals(1, fake.getForecastCalls());
        assertEquals(1, fake.getAirQualityCalls());

        // t + 20m: forecast expired (15m TTL), AQI still fresh (30m TTL)
        clock.advance(Duration.ofMinutes(10));
        cached.fetchSnapshot(CityLocation.DHAKA);
        assertEquals(2, fake.getForecastCalls());
        assertEquals(1, fake.getAirQualityCalls());

        // t + 60m + offline error: falls back to stale cache with fromCache=true
        clock.advance(Duration.ofMinutes(40));
        fake.failingWith(new NetworkUnavailableException("offline"));
        WeatherSnapshot offlineFallback = cached.fetchSnapshot(CityLocation.DHAKA);
        assertTrue(offlineFallback.fromCache());

        // City with no cached entry still throws when offline
        assertThrows(NetworkUnavailableException.class, () ->
                cached.fetchSnapshot(new CityLocation("Tokyo", "Japan", 35.67, 139.65, "Asia/Tokyo")));
    }

    private static ForecastData sampleForecast(Instant fetched) {
        List<ForecastData.HourForecast> hours = new ArrayList<>();
        LocalDateTime start = LocalDateTime.of(2026, 12, 5, 6, 0);
        for (int i = 0; i < 24; i++) {
            hours.add(new ForecastData.HourForecast(start.plusHours(i), 22.0, 10, 2.0, WeatherCondition.CLEAR, 10));
        }
        return new ForecastData("UTC", 22.0, WeatherCondition.CLEAR, 10,
                LocalTime.of(6, 0), LocalTime.of(17, 30), hours, fetched);
    }

    private static AirQuality sampleAirQuality(Instant fetched) {
        List<AirQuality.HourAirQuality> hours = new ArrayList<>();
        LocalDateTime start = LocalDateTime.of(2026, 12, 5, 6, 0);
        for (int i = 0; i < 24; i++) {
            hours.add(new AirQuality.HourAirQuality(start.plusHours(i), 18.0, 45));
        }
        return new AirQuality("UTC", hours, fetched);
    }
}
