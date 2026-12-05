package com.daypulse.weather;

import com.daypulse.core.CityLocation;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/**
 * Unified immutable snapshot combining forecast and air-quality observations for a city.
 */
public record WeatherSnapshot(
        CityLocation city,
        double currentTempCelsius,
        WeatherCondition currentCondition,
        int currentCloudCover,
        double currentUv,
        double currentPm25,
        int currentUsAqi,
        LocalTime sunrise,
        LocalTime sunset,
        List<HourlyPoint> next24Hours,
        Instant fetchedAt,
        boolean fromCache) {

    public int peakNext12hRainProbability() {
        return next24Hours.stream()
                .limit(12)
                .mapToInt(HourlyPoint::precipitationProbability)
                .max()
                .orElse(0);
    }

    public AqiCategory aqiCategory() {
        return AqiCategory.fromUsAqi(currentUsAqi);
    }
}
