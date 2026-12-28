package com.daypulse.model;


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
        int limit = Math.min(12, next24Hours.size());
        int peak = 0;
        for (int i = 0; i < limit; i++) {
            int prob = next24Hours.get(i).precipitationProbability();
            if (prob > peak) {
                peak = prob;
            }
        }
        return peak;
    }

    public AqiCategory aqiCategory() {
        return AqiCategory.fromUsAqi(currentUsAqi);
    }
}
