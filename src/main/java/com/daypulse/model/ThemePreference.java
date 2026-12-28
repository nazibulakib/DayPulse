package com.daypulse.model;

import java.time.LocalTime;

/**
 * User theme preference: follow sunrise/sunset automatically, or pin Dark/Light.
 */
public enum ThemePreference {
    AUTO("Auto (Sun)"),
    DARK("Dark"),
    LIGHT("Light");

    private final String label;

    ThemePreference(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /**
     * Resolves concrete {@link ThemeMode} using city sunrise/sunset bounds,
     * falling back to 06:00–18:30 when solar times are not yet loaded.
     */
    public ThemeMode resolve(LocalTime cityNow, LocalTime sunrise, LocalTime sunset) {
        if (this == DARK) {
            return ThemeMode.DARK;
        }
        if (this == LIGHT) {
            return ThemeMode.LIGHT;
        }
        LocalTime start = sunrise;
        if (start == null) {
            start = LocalTime.of(6, 0);
        }
        LocalTime end = sunset;
        if (end == null) {
            end = LocalTime.of(18, 30);
        }
        boolean daytime = !cityNow.isBefore(start) && cityNow.isBefore(end);
        if (daytime) {
            return ThemeMode.LIGHT;
        }
        return ThemeMode.DARK;
    }
}
