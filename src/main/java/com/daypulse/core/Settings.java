package com.daypulse.core;

import java.time.LocalTime;
import java.util.List;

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
        List<String> musicFolders,
        boolean onboardingCompleted) {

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
                List.of(),
                false);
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
        List<String> safeFolders = musicFolders == null ? List.of() : List.copyOf(musicFolders);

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
                safeFolders,
                onboardingCompleted);
    }

    public Settings withUserName(String value) {
        return new Settings(value, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, musicFolders, onboardingCompleted)
                .sanitized();
    }

    public Settings withCity(CityLocation value) {
        return new Settings(userName, value, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, musicFolders, onboardingCompleted)
                .sanitized();
    }

    public Settings withThemePreference(ThemePreference value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, value, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, musicFolders, onboardingCompleted)
                .sanitized();
    }

    public Settings withReduceMotion(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, value, alertSoundEnabled, musicFolders, onboardingCompleted)
                .sanitized();
    }

    public Settings withOnboardingCompleted(boolean value) {
        return new Settings(userName, city, temperatureUnit, timeFormat, themePreference, bedtime,
                caffeineHalfLifeHours, textScalePercent, reduceMotion, alertSoundEnabled, musicFolders, value)
                .sanitized();
    }
}
