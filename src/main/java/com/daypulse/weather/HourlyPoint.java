package com.daypulse.weather;

import java.time.LocalDateTime;

/**
 * Single hourly weather + air-quality data point in the city's local timezone.
 */
public record HourlyPoint(
        LocalDateTime localTime,
        double temperatureCelsius,
        int precipitationProbability,
        double uvIndex,
        WeatherCondition condition,
        int cloudCoverPercent,
        double pm25,
        int usAqi) {
}
