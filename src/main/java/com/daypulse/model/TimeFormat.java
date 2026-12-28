package com.daypulse.model;

/**
 * Clock display format preference (12-hour vs 24-hour).
 */
public enum TimeFormat {
    HOUR_12("12-hour"),
    HOUR_24("24-hour");

    private final String label;

    TimeFormat(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean is24Hour() {
        return this == HOUR_24;
    }
}
