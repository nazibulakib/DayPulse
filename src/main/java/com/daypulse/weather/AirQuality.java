package com.daypulse.weather;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cached hourly air-quality payload from Open-Meteo (30-minute TTL).
 */
public record AirQuality(
        String timezoneId,
        List<HourAirQuality> hourly,
        Instant fetchedAt) {

    public record HourAirQuality(
            LocalDateTime localTime,
            double pm25,
            int usAqi) {
    }
}
