package com.daypulse.weather;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Cached forecast payload from Open-Meteo (15-minute TTL).
 */
public record ForecastData(
        String timezoneId,
        double currentTempCelsius,
        WeatherCondition currentCondition,
        int currentCloudCover,
        LocalTime sunrise,
        LocalTime sunset,
        List<HourForecast> hourly,
        Instant fetchedAt) {

    public record HourForecast(
            LocalDateTime localTime,
            double temperatureCelsius,
            int precipitationProbability,
            double uvIndex,
            WeatherCondition condition,
            int cloudCoverPercent) {
    }
}
