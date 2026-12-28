package com.daypulse.model;

/**
 * Immutable overrides configured from the Dev/Demo panel ({@code Ctrl+Shift+D})
 * so sky conditions, AQI haze, time-of-day, and offline behavior can be demonstrated anytime.
 */
public record DemoOverrides(
        WeatherConditionOverride weatherCondition,
        AqiOverride aqiOverride,
        TimeOfDayOverride timeOfDay,
        boolean simulateOffline) {

    public enum WeatherConditionOverride {
        LIVE("Live Weather"),
        CLEAR("Clear Sky"),
        CLOUDY("Cloudy"),
        RAIN("Rainy"),
        HEAVY_RAIN("Heavy Rain"),
        STORM("Storm");

        private final String label;

        WeatherConditionOverride(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum AqiOverride {
        LIVE("Live AQI", -1),
        GOOD("Good (25)", 25),
        MODERATE("Moderate (80)", 80),
        HIGH("High AQI (175)", 175);

        private final String label;
        private final int value;

        AqiOverride(String label, int value) {
            this.label = label;
            this.value = value;
        }

        public int getValue() {
            return value;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum TimeOfDayOverride {
        LIVE("Live Sun Clock"),
        DAWN("Dawn"),
        DAY("Daylight"),
        GOLDEN_HOUR("Golden Hour"),
        DUSK("Dusk"),
        NIGHT("Night");

        private final String label;

        TimeOfDayOverride(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static DemoOverrides none() {
        return new DemoOverrides(
                WeatherConditionOverride.LIVE,
                AqiOverride.LIVE,
                TimeOfDayOverride.LIVE,
                false);
    }

    public boolean hasActiveOverrides() {
        return weatherCondition != WeatherConditionOverride.LIVE
                || aqiOverride != AqiOverride.LIVE
                || timeOfDay != TimeOfDayOverride.LIVE
                || simulateOffline;
    }
}
