package com.daypulse.model;

/**
 * Visual theme options for DayPulse.
 * Phase 1 adds automatic sunrise/sunset switching.
 */
public enum ThemeMode {
    DARK("Dark", "/css/dark.css", "theme-dark"),
    LIGHT("Light", "/css/light.css", "theme-light");

    private final String displayName;
    private final String stylesheetPath;
    private final String webClass;

    ThemeMode(String displayName, String stylesheetPath, String webClass) {
        this.displayName = displayName;
        this.stylesheetPath = stylesheetPath;
        this.webClass = webClass;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getStylesheetPath() {
        return stylesheetPath;
    }

    public String getWebClass() {
        return webClass;
    }
}
