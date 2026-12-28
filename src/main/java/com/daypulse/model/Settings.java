package com.daypulse.model;

/**
 * Immutable user preferences persisted in {@code ~/.daypulse/settings.json}.
 */
public record Settings(
        String userName,
        CityLocation city,
        TemperatureUnit temperatureUnit,
        TimeFormat timeFormat,
        ThemePreference themePreference,
        int textScalePercent,
        boolean reduceMotion,
        boolean alertSoundEnabled,
        boolean onboardingCompleted,
        double comfortMinC,
        double comfortMaxC) {

    public static final double DEFAULT_COMFORT_MIN_C = 18.0;
    public static final double DEFAULT_COMFORT_MAX_C = 27.0;

    /**
     * Convenience constructor preserving default outdoor comfort temperature bounds.
     */
    public Settings(
            String userName,
            CityLocation city,
            TemperatureUnit temperatureUnit,
            TimeFormat timeFormat,
            ThemePreference themePreference,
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
        String safeName = "";
        if (userName != null) {
            safeName = userName.trim();
        }
        CityLocation safeCity = city;
        if (safeCity == null || safeCity.name() == null || safeCity.name().isBlank()) {
            safeCity = CityLocation.DHAKA;
        }
        TemperatureUnit safeUnit = temperatureUnit;
        if (safeUnit == null) {
            safeUnit = TemperatureUnit.CELSIUS;
        }
        TimeFormat safeTime = timeFormat;
        if (safeTime == null) {
            safeTime = TimeFormat.HOUR_12;
        }
        ThemePreference safeTheme = themePreference;
        if (safeTheme == null) {
            safeTheme = ThemePreference.AUTO;
        }
        int safeScale;
        if (textScalePercent == 0) {
            safeScale = 100;
        } else {
            safeScale = Math.max(90, Math.min(130, textScalePercent));
        }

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
                safeScale,
                reduceMotion,
                alertSoundEnabled,
                onboardingCompleted,
                safeMinC,
                safeMaxC);
    }

    public Settings withUserName(String value) {
        return new Settings(value, city, temperatureUnit, timeFormat, themePreference,
                textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withCity(CityLocation value) {
        return new Settings(userName, value, temperatureUnit, timeFormat, themePreference,
                textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withThemePreference(ThemePreference value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, value,
                textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withReduceMotion(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference,
                textScalePercent, value, alertSoundEnabled, onboardingCompleted,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withOnboardingCompleted(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference,
                textScalePercent, reduceMotion, alertSoundEnabled, value,
                comfortMinC, comfortMaxC).sanitized();
    }

    public Settings withComfortRange(double minCelsius, double maxCelsius) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference,
                textScalePercent, reduceMotion, alertSoundEnabled, onboardingCompleted,
                minCelsius, maxCelsius).sanitized();
    }
}
