package com.daypulse.weather;

import com.daypulse.core.DemoOverrides;
import com.daypulse.core.DemoOverrides.AqiOverride;
import com.daypulse.core.DemoOverrides.TimeOfDayOverride;
import com.daypulse.core.DemoOverrides.WeatherConditionOverride;

import java.time.Duration;
import java.time.LocalTime;

/**
 * Immutable visual state driving the Living Sky Canvas (phase, sun/moon arc,
 * cloud cover, rain streaks, lightning storm flag, and AQI amber haze).
 */
public record SkyState(
        SkyPhase phase,
        double sunArcProgress,
        double moonArcProgress,
        double cloudCover,
        double rainIntensity,
        boolean storm,
        int usAqi,
        double amberHazeAlpha) {

    public static SkyState initialDay() {
        return new SkyState(SkyPhase.DAY, 0.5, -1.0, 0.18, 0.0, false, 35, 0.0);
    }

    public static SkyState compute(WeatherSnapshot snapshot, LocalTime cityTime, DemoOverrides overrides) {
        DemoOverrides ov = overrides != null ? overrides : DemoOverrides.none();
        LocalTime sunrise = snapshot != null && snapshot.sunrise() != null ? snapshot.sunrise() : LocalTime.of(6, 0);
        LocalTime sunset = snapshot != null && snapshot.sunset() != null ? snapshot.sunset() : LocalTime.of(18, 0);
        LocalTime effectiveTime = applyTimeOverride(cityTime, sunrise, sunset, ov.timeOfDay());

        SkyPhase phase = resolvePhase(effectiveTime, sunrise, sunset, ov.timeOfDay());
        double sunArc = computeSunArc(effectiveTime, sunrise, sunset, phase);
        double moonArc = computeMoonArc(effectiveTime, sunrise, sunset, phase);

        double cloudCover = snapshot != null ? snapshot.currentCloudCover() / 100.0 : 0.25;
        double rainIntensity = snapshot != null ? snapshot.currentCondition().getRainIntensity() : 0.0;
        boolean storm = snapshot != null && snapshot.currentCondition().isStorm();

        if (ov.weatherCondition() != WeatherConditionOverride.LIVE) {
            switch (ov.weatherCondition()) {
                case CLEAR -> {
                    cloudCover = 0.06;
                    rainIntensity = 0.0;
                    storm = false;
                }
                case CLOUDY -> {
                    cloudCover = 0.78;
                    rainIntensity = 0.0;
                    storm = false;
                }
                case RAIN -> {
                    cloudCover = 0.88;
                    rainIntensity = 0.62;
                    storm = false;
                }
                case HEAVY_RAIN -> {
                    cloudCover = 0.97;
                    rainIntensity = 1.0;
                    storm = false;
                }
                case STORM -> {
                    cloudCover = 0.99;
                    rainIntensity = 1.0;
                    storm = true;
                }
                default -> {
                }
            }
        }

        int usAqi = ov.aqiOverride() != AqiOverride.LIVE
                ? ov.aqiOverride().getValue()
                : (snapshot != null ? snapshot.currentUsAqi() : 35);
        double haze = computeHazeAlpha(usAqi);

        return new SkyState(phase, sunArc, moonArc, clamp01(cloudCover), clamp01(rainIntensity), storm, usAqi, haze);
    }

    private static LocalTime applyTimeOverride(
            LocalTime liveTime,
            LocalTime sunrise,
            LocalTime sunset,
            TimeOfDayOverride override) {
        if (override == null || override == TimeOfDayOverride.LIVE) {
            return liveTime != null ? liveTime : LocalTime.of(12, 0);
        }
        return switch (override) {
            case DAWN -> sunrise.minusMinutes(10);
            case DAY -> {
                long dayMinutes = Duration.between(sunrise, sunset).toMinutes();
                yield sunrise.plusMinutes(Math.max(60, dayMinutes / 2));
            }
            case GOLDEN_HOUR -> sunset.minusMinutes(30);
            case DUSK -> sunset.plusMinutes(15);
            case NIGHT -> LocalTime.of(22, 30);
            case LIVE -> liveTime;
        };
    }

    private static SkyPhase resolvePhase(
            LocalTime t,
            LocalTime sunrise,
            LocalTime sunset,
            TimeOfDayOverride override) {
        if (override != null && override != TimeOfDayOverride.LIVE) {
            return switch (override) {
                case DAWN -> SkyPhase.DAWN;
                case DAY -> SkyPhase.DAY;
                case GOLDEN_HOUR -> SkyPhase.GOLDEN_HOUR;
                case DUSK -> SkyPhase.DUSK;
                case NIGHT -> SkyPhase.NIGHT;
                case LIVE -> SkyPhase.DAY;
            };
        }
        LocalTime dawnStart = sunrise.minusMinutes(40);
        LocalTime dayStart = sunrise.plusMinutes(25);
        LocalTime goldenStart = sunset.minusMinutes(55);
        LocalTime duskEnd = sunset.plusMinutes(40);

        if (!t.isBefore(dawnStart) && t.isBefore(dayStart)) {
            return SkyPhase.DAWN;
        }
        if (!t.isBefore(dayStart) && t.isBefore(goldenStart)) {
            return SkyPhase.DAY;
        }
        if (!t.isBefore(goldenStart) && !t.isAfter(sunset)) {
            return SkyPhase.GOLDEN_HOUR;
        }
        if (t.isAfter(sunset) && !t.isAfter(duskEnd)) {
            return SkyPhase.DUSK;
        }
        return SkyPhase.NIGHT;
    }

    private static double computeSunArc(LocalTime t, LocalTime sunrise, LocalTime sunset, SkyPhase phase) {
        if (phase == SkyPhase.NIGHT) {
            return -1.0;
        }
        LocalTime arcStart = sunrise.minusMinutes(25);
        LocalTime arcEnd = sunset.plusMinutes(25);
        double total = Math.max(1.0, Duration.between(arcStart, arcEnd).toMinutes());
        double elapsed = Duration.between(arcStart, t).toMinutes();
        return clamp01(elapsed / total);
    }

    private static double computeMoonArc(LocalTime t, LocalTime sunrise, LocalTime sunset, SkyPhase phase) {
        if (phase == SkyPhase.DAY || phase == SkyPhase.GOLDEN_HOUR) {
            return -1.0;
        }
        int afterSunsetMinutes = !t.isBefore(sunset)
                ? (t.toSecondOfDay() - sunset.toSecondOfDay()) / 60
                : (1440 - sunset.toSecondOfDay() / 60) + (t.toSecondOfDay() / 60);
        int nightSpan = Math.max(60, 1440 - (sunset.toSecondOfDay() - sunrise.toSecondOfDay()) / 60);
        return clamp01(afterSunsetMinutes / (double) nightSpan);
    }

    public static double computeHazeAlpha(int usAqi) {
        if (usAqi <= 50) {
            return 0.0;
        }
        // Smoothly ramps from subtle tint at AQI 51 to prominent amber haze at 175+
        return clamp01((usAqi - 50) / 130.0) * 0.46;
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
