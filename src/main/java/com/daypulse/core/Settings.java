package com.daypulse.core;

import java.time.LocalTime;

/**
 * Immutable user preferences persisted in {@code ~/.daypulse/settings.json}.
 */
public record Settings(
        String userName,
        CityLocation city,
        TemperatureUnit temperatureUnit,
        TimeFormat timeFormat,
        ThemePreference themePreference,
        LocalTime bedtime,
        double caffeineHalfLifeHours,
        int textScalePercent,
        boolean reduceMotion,
        boolean alertSoundEnabled,
        boolean onboardingCompleted,
        double comfortMinC,
        double comfortMaxC) {

    public static final double DEFAULT_COMFORT_MIN_C = 18.0;
    public static final double DEFAULT_COMFORT_MAX_C = 27.0;

    /**
     * Backwards-compatible 11-argument constructor preserving existing callers and fixtures.
     */
    public Settings(
            String userName,
            CityLocation city,
            TemperatureUnit temperatureUnit,
            TimeFormat timeFormat,
            ThemePreference themePreference,
            LocalTime bedtime,
            double caffeineHalfLifeHours,
            int textScalePercent,
            boolean reduceMotion,
            boolean alertSoundEnabled,
            boolean onboardingCompleted) {
        this(
                userName,
                city,
                temperatureUnit,
                timeFormat,
                themePreference,
                bedtime,
                caffeineHalfLifeHours,
                textScalePercent,
                reduceMotion,
                alertSoundEnabled,
                onboardingCompleted,
                DEFAULT_COMFORT_MIN_C,
                DEFAULT_COMFORT_MAX_C);
    }

    public static Settings defaults() {
        return new Settings(
                "",
                CityLocation.DHAKA,
                TemperatureUnit.CELSIUS,
                TimeFormat.HOUR_12,
                ThemePreference.AUTO,
                LocalTime.of(23, 0),
                5.0,
                100,
                false,
                true,
                false,
                DEFAULT_COMFORT_MIN_C,
                DEFAULT_COMFORT_MAX_C);
    }

    /**
     * Normalizes null fields (from partial JSON files) and clamps numeric bounds.
     */
    public Settings sanitized() {
        String safeName = userName == null ? "" : userName.trim();
        CityLocation safeCity = (city == null || city.name() == null || city.name().isBlank())
                ? CityLocation.DHAKA
                : city;
        TemperatureUnit safeUnit = temperatureUnit != null ? temperatureUnit : TemperatureUnit.CELSIUS;
        TimeFormat safeTime = timeFormat != null ? timeFormat : TimeFormat.HOUR_12;
        ThemePreference safeTheme = themePreference != null ? themePreference : ThemePreference.AUTO;
        LocalTime safeBedtime = bedtime != null ? bedtime : LocalTime.of(23, 0);
        double safeHalfLife = caffeineHalfLifeHours <= 0
                ? 5.0
                : Math.max(3.0, Math.min(8.0, caffeineHalfLifeHours));
        int safeScale = textScalePercent == 0
                ? 100
                : Math.max(90, Math.min(130, textScalePercent));

        double rawMin = comfortMinC;
        double rawMax = comfortMaxC;
        double safeMinC;
        double safeMaxC;
        if (Math.abs(rawMin) < 1e-6 && Math.abs(rawMax) < 1e-6) {
            safeMinC = DEFAULT_COMFORT_MIN_C;
            safeMaxC = DEFAULT_COMFORT_MAX_C;
        } else {
            safeMinC = Math.max(5.0, Math.min(35.0, rawMin));
            safeMaxC = Math.max(safeMinC + 2.0, Math.min(40.0, rawMax));
        }

        return new Settings(
                safeName,
                safeCity,
                safeUnit,
                safeTime,
                safeTheme,
                safeBedtime,
                safeHalfLife,
                safeScale,
                reduceMotion,
                alertSoundEnabled,
                onboardingCompleted,
                safeMinC,
                safeMaxC);
    }

    public Settings withUserName(String value) {
        return new Settings(value, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withCity(CityLocation value) {
        return new Settings(userName, value, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withThemePreference(ThemePreference value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, value, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withReduceMotion(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, value, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withOnboardingCompleted(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, value,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withCaffeineHalfLifeHours(double value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                value, textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withComfortRange(double minCelsius, double maxCelsius) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                minCelsius, maxCelsius).sanitized();
    }
}
