package com.daypulse.model;

/**
 * Simplified weather condition mapped from WMO weather interpretation codes
 * returned by Open-Meteo.
 */
public enum WeatherCondition {
    CLEAR("Clear Sky", 0.05, 0.0, false),
    MAINLY_CLEAR("Mainly Clear", 0.20, 0.0, false),
    PARTLY_CLOUDY("Partly Cloudy", 0.50, 0.0, false),
    OVERCAST("Overcast", 0.88, 0.0, false),
    FOG("Foggy", 0.72, 0.0, false),
    DRIZZLE("Light Drizzle", 0.78, 0.30, false),
    RAIN("Rain", 0.88, 0.65, false),
    HEAVY_RAIN("Heavy Rain", 0.96, 1.00, false),
    SNOW("Snow", 0.85, 0.45, false),
    THUNDERSTORM("Thunderstorm", 0.98, 1.00, true);

    private final String label;
    private final double defaultCloudCover;
    private final double rainIntensity;
    private final boolean storm;

    WeatherCondition(String label, double defaultCloudCover, double rainIntensity, boolean storm) {
        this.label = label;
        this.defaultCloudCover = defaultCloudCover;
        this.rainIntensity = rainIntensity;
        this.storm = storm;
    }

    public String getLabel() {
        return label;
    }

    public double getDefaultCloudCover() {
        return defaultCloudCover;
    }

    public double getRainIntensity() {
        return rainIntensity;
    }

    public boolean isStorm() {
        return storm;
    }

    public boolean isRainy() {
        return rainIntensity > 0.0;
    }

    /**
     * Maps Open-Meteo WMO interpretation codes (0–99) to {@link WeatherCondition}.
     */
    public static WeatherCondition fromWmoCode(int code) {
        switch (code) {
            case 0:
                return CLEAR;
            case 1:
                return MAINLY_CLEAR;
            case 2:
                return PARTLY_CLOUDY;
            case 3:
                return OVERCAST;
            case 45:
            case 48:
                return FOG;
            case 51:
            case 53:
            case 55:
            case 56:
            case 57:
                return DRIZZLE;
            case 61:
            case 63:
            case 66:
            case 80:
            case 81:
                return RAIN;
            case 65:
            case 67:
            case 82:
                return HEAVY_RAIN;
            case 71:
            case 73:
            case 75:
            case 77:
            case 85:
            case 86:
                return SNOW;
            case 95:
            case 96:
            case 99:
                return THUNDERSTORM;
            default:
                return PARTLY_CLOUDY;
        }
    }
}
