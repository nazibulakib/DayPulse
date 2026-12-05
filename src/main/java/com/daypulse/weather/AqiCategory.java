package com.daypulse.weather;

/**
 * US EPA Air Quality Index category with accessible label and color tokens.
 */
public enum AqiCategory {
    GOOD("Good", "chip-mint", "#6EE7B7", 0, 50),
    MODERATE("Moderate", "chip-amber", "#FFB86B", 51, 100),
    SENSITIVE("Unhealthy for Sensitive", "chip-amber", "#FB923C", 101, 150),
    UNHEALTHY("Unhealthy", "chip-coral", "#FF7A7A", 151, 200),
    VERY_UNHEALTHY("Very Unhealthy", "chip-coral", "#F43F5E", 201, 300),
    HAZARDOUS("Hazardous", "chip-coral", "#DC2626", 301, 999);

    private final String label;
    private final String chipClass;
    private final String colorHex;
    private final int minInclusive;
    private final int maxInclusive;

    AqiCategory(String label, String chipClass, String colorHex, int minInclusive, int maxInclusive) {
        this.label = label;
        this.chipClass = chipClass;
        this.colorHex = colorHex;
        this.minInclusive = minInclusive;
        this.maxInclusive = maxInclusive;
    }

    public String getLabel() {
        return label;
    }

    public String getChipClass() {
        return chipClass;
    }

    public String getColorHex() {
        return colorHex;
    }

    public static AqiCategory fromUsAqi(int usAqi) {
        int clamped = Math.max(0, usAqi);
        for (AqiCategory cat : values()) {
            if (clamped >= cat.minInclusive && clamped <= cat.maxInclusive) {
                return cat;
            }
        }
        return HAZARDOUS;
    }
}
