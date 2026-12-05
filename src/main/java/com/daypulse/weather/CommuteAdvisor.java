package com.daypulse.weather;

import com.daypulse.core.TemperatureUnit;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Scans the next 24 hours of weather and air quality to recommend the best contiguous
 * outdoor window (at least 60 minutes) along with protective gear advice.
 */
public class CommuteAdvisor {

    public static final double DEFAULT_COMFORT_MIN_C = 18.0;
    public static final double DEFAULT_COMFORT_MAX_C = 27.0;
    public static final double DEFAULT_UV_THRESHOLD = 6.0;

    private final double comfortMinCelsius;
    private final double comfortMaxCelsius;
    private final double uvThreshold;

    public CommuteAdvisor() {
        this(DEFAULT_COMFORT_MIN_C, DEFAULT_COMFORT_MAX_C, DEFAULT_UV_THRESHOLD);
    }

    public CommuteAdvisor(double comfortMinCelsius, double comfortMaxCelsius, double uvThreshold) {
        this.comfortMinCelsius = comfortMinCelsius;
        this.comfortMaxCelsius = comfortMaxCelsius;
        this.uvThreshold = uvThreshold;
    }

    public CommuteAdvice advise(WeatherSnapshot snapshot, TemperatureUnit unit) {
        List<HourlyPoint> hours = snapshot.next24Hours();
        if (hours.isEmpty()) {
            LocalDateTime now = LocalDateTime.now();
            CommuteWindow fallback = new CommuteWindow(
                    now, now.plusHours(1), 50.0, snapshot.currentTempCelsius(),
                    0, snapshot.currentUsAqi(), snapshot.currentUv(), true,
                    "Insufficient hourly forecast; check current conditions.");
            return new CommuteAdvice(fallback, List.of(), gearFor(fallback.maxUsAqi(), 0, fallback.maxUv()), fallback.reason());
        }

        List<CommuteWindow> candidates = buildCandidates(hours, snapshot.sunrise(), snapshot.sunset(), unit);
        candidates.sort(Comparator.comparingDouble(CommuteWindow::score).reversed());

        CommuteWindow best = candidates.get(0);
        List<CommuteWindow> alternatives = new ArrayList<>();
        for (int i = 1; i < candidates.size() && alternatives.size() < 2; i++) {
            CommuteWindow candidate = candidates.get(i);
            if (!overlaps(best, candidate) && alternatives.stream().noneMatch(a -> overlaps(a, candidate))) {
                alternatives.add(candidate);
            }
        }

        List<String> gear = gearFor(best.maxUsAqi(), best.maxRainProbability(), best.maxUv());
        return new CommuteAdvice(best, List.copyOf(alternatives), gear, best.reason());
    }

    private List<CommuteWindow> buildCandidates(
            List<HourlyPoint> hours,
            LocalTime sunrise,
            LocalTime sunset,
            TemperatureUnit unit) {
        List<CommuteWindow> windows = new ArrayList<>();
        int span = hours.size() >= 2 ? 2 : 1;
        for (int i = 0; i <= hours.size() - span; i++) {
            List<HourlyPoint> slice = hours.subList(i, i + span);
            windows.add(scoreSlice(slice, sunrise, sunset, unit));
        }
        return windows;
    }

    private CommuteWindow scoreSlice(
            List<HourlyPoint> slice,
            LocalTime sunrise,
            LocalTime sunset,
            TemperatureUnit unit) {
        double avgTemp = slice.stream().mapToDouble(HourlyPoint::temperatureCelsius).average().orElse(22.0);
        int maxRain = slice.stream().mapToInt(HourlyPoint::precipitationProbability).max().orElse(0);
        int maxAqi = slice.stream().mapToInt(HourlyPoint::usAqi).max().orElse(25);
        double maxUv = slice.stream().mapToDouble(HourlyPoint::uvIndex).max().orElse(0.0);
        boolean daylight = slice.stream().anyMatch(p -> isDaylight(p.localTime().toLocalTime(), sunrise, sunset));

        double score = 100.0;
        score -= Math.min(45.0, maxAqi * 0.25);
        score -= Math.min(35.0, maxRain * 0.45);
        if (avgTemp < comfortMinCelsius) {
            score -= Math.min(25.0, (comfortMinCelsius - avgTemp) * 2.2);
        } else if (avgTemp > comfortMaxCelsius) {
            score -= Math.min(25.0, (avgTemp - comfortMaxCelsius) * 2.2);
        }
        if (maxUv > uvThreshold) {
            score -= Math.min(20.0, (maxUv - uvThreshold) * 3.5);
        }
        if (daylight) {
            score += 10.0;
        }
        score = Math.max(0.0, Math.min(100.0, score));

        LocalDateTime start = slice.get(0).localTime();
        LocalDateTime end = slice.get(slice.size() - 1).localTime().plusHours(1);
        String reason = buildReason(avgTemp, maxRain, maxAqi, maxUv, daylight, unit);
        return new CommuteWindow(start, end, score, avgTemp, maxRain, maxAqi, maxUv, daylight, reason);
    }

    public static List<String> gearFor(int usAqi, int rainProb, double uvIndex) {
        List<String> gear = new ArrayList<>();
        if (usAqi > 100) {
            gear.add("Mask (US AQI " + usAqi + ")");
        }
        if (rainProb >= 40) {
            gear.add("Umbrella (" + rainProb + "% rain)");
        }
        if (uvIndex >= 6.0) {
            gear.add(String.format(Locale.ROOT, "Sunscreen (UV %.1f)", uvIndex));
        }
        if (gear.isEmpty()) {
            gear.add("No extra weather gear needed");
        }
        return List.copyOf(gear);
    }

    private String buildReason(
            double avgTempC,
            int maxRain,
            int maxAqi,
            double maxUv,
            boolean daylight,
            TemperatureUnit unit) {
        int displayTemp = (int) Math.round(unit.formatValue(avgTempC));
        String rainPhrase = maxRain < 20 ? "Dry (" + maxRain + "% rain)" : maxRain + "% rain risk";
        String aqiPhrase = maxAqi <= 50 ? "clean air (AQI " + maxAqi + ")"
                : (maxAqi <= 100 ? "moderate AQI " + maxAqi : "elevated AQI " + maxAqi);
        String lightPhrase = daylight ? "daylight hours" : "cooler evening air";
        if (maxUv >= uvThreshold) {
            return String.format(Locale.ROOT, "%s, %d%s, %s, high UV (%.1f)",
                    rainPhrase, displayTemp, unit.getSymbol(), aqiPhrase, maxUv);
        }
        return String.format(Locale.ROOT, "%s, %d%s, %s during %s",
                rainPhrase, displayTemp, unit.getSymbol(), aqiPhrase, lightPhrase);
    }

    private static boolean isDaylight(LocalTime time, LocalTime sunrise, LocalTime sunset) {
        LocalTime sr = sunrise != null ? sunrise : LocalTime.of(6, 0);
        LocalTime ss = sunset != null ? sunset : LocalTime.of(18, 0);
        return !time.isBefore(sr) && time.isBefore(ss);
    }

    private static boolean overlaps(CommuteWindow a, CommuteWindow b) {
        return a.start().isBefore(b.end()) && b.start().isBefore(a.end());
    }
}
