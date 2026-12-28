package com.daypulse.model;

import com.daypulse.model.DemoOverrides.AqiOverride;
import com.daypulse.model.DemoOverrides.TimeOfDayOverride;
import com.daypulse.model.DemoOverrides.WeatherConditionOverride;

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
        DemoOverrides ov = overrides;
        if (ov == null) {
            ov = DemoOverrides.none();
        }
        LocalTime sunrise = LocalTime.of(6, 0);
        if (snapshot != null && snapshot.sunrise() != null) {
            sunrise = snapshot.sunrise();
        }
        LocalTime sunset = LocalTime.of(18, 0);
        if (snapshot != null && snapshot.sunset() != null) {
            sunset = snapshot.sunset();
        }
        LocalTime effectiveTime = applyTimeOverride(cityTime, sunrise, sunset, ov.timeOfDay());

        SkyPhase phase = resolvePhase(effectiveTime, sunrise, sunset, ov.timeOfDay());
        double sunArc = computeSunArc(effectiveTime, sunrise, sunset, phase);
        double moonArc = computeMoonArc(effectiveTime, sunrise, sunset, phase);

        double cloudCover = 0.25;
        double rainIntensity = 0.0;
        boolean storm = false;
        if (snapshot != null) {
            cloudCover = snapshot.currentCloudCover() / 100.0;
            rainIntensity = snapshot.currentCondition().getRainIntensity();
            storm = snapshot.currentCondition().isStorm();
        }

        if (ov.weatherCondition() != WeatherConditionOverride.LIVE) {
            switch (ov.weatherCondition()) {
                case CLEAR:
                    cloudCover = 0.06;
                    rainIntensity = 0.0;
                    storm = false;
                    break;
                case CLOUDY:
                    cloudCover = 0.78;
                    rainIntensity = 0.0;
                    storm = false;
                    break;
                case RAIN:
                    cloudCover = 0.88;
                    rainIntensity = 0.62;
                    storm = false;
                    break;
                case HEAVY_RAIN:
                    cloudCover = 0.97;
                    rainIntensity = 1.0;
                    storm = false;
                    break;
                case STORM:
                    cloudCover = 0.99;
                    rainIntensity = 1.0;
                    storm = true;
                    break;
                default:
                    break;
            }
        }

        int usAqi;
        if (ov.aqiOverride() != AqiOverride.LIVE) {
            usAqi = ov.aqiOverride().getValue();
        } else if (snapshot != null) {
            usAqi = snapshot.currentUsAqi();
        } else {
            usAqi = 35;
        }
        double haze = computeHazeAlpha(usAqi);

        return new SkyState(phase, sunArc, moonArc, clamp01(cloudCover), clamp01(rainIntensity), storm, usAqi, haze);
    }

    private static LocalTime applyTimeOverride(
            LocalTime liveTime,
            LocalTime sunrise,
            LocalTime sunset,
            TimeOfDayOverride override) {
        if (override == null || override == TimeOfDayOverride.LIVE) {
            if (liveTime != null) {
                return liveTime;
            }
            return LocalTime.of(12, 0);
        }
        switch (override) {
            case DAWN:
                return sunrise.minusMinutes(10);
            case DAY:
                long dayMinutes = Duration.between(sunrise, sunset).toMinutes();
                return sunrise.plusMinutes(Math.max(60, dayMinutes / 2));
            case GOLDEN_HOUR:
                return sunset.minusMinutes(30);
            case DUSK:
                return sunset.plusMinutes(15);
            case NIGHT:
                return LocalTime.of(22, 30);
            case LIVE:
            default:
                return liveTime;
        }
    }

    private static SkyPhase resolvePhase(
            LocalTime t,
            LocalTime sunrise,
            LocalTime sunset,
            TimeOfDayOverride override) {
        if (override != null && override != TimeOfDayOverride.LIVE) {
            switch (override) {
                case DAWN:
                    return SkyPhase.DAWN;
                case GOLDEN_HOUR:
                    return SkyPhase.GOLDEN_HOUR;
                case DUSK:
                    return SkyPhase.DUSK;
                case NIGHT:
                    return SkyPhase.NIGHT;
                case DAY:
                case LIVE:
                default:
                    return SkyPhase.DAY;
            }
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
        int afterSunsetMinutes;
        if (!t.isBefore(sunset)) {
            afterSunsetMinutes = (t.toSecondOfDay() - sunset.toSecondOfDay()) / 60;
        } else {
            afterSunsetMinutes = (1440 - sunset.toSecondOfDay() / 60) + (t.toSecondOfDay() / 60);
        }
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
