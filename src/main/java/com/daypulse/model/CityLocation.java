package com.daypulse.model;

import java.util.List;

/**
 * Immutable geographic location with IANA timezone identifier.
 */
public record CityLocation(
        String name,
        String country,
        double latitude,
        double longitude,
        String zoneId) {

    public static final CityLocation DHAKA = new CityLocation(
            "Dhaka", "Bangladesh", 23.8103, 90.4125, "Asia/Dhaka");

    public static final List<CityLocation> PRESETS = List.of(
            DHAKA,
            new CityLocation("Chattogram", "Bangladesh", 22.3569, 91.7832, "Asia/Dhaka"),
            new CityLocation("Sylhet", "Bangladesh", 24.8949, 91.8687, "Asia/Dhaka"),
            new CityLocation("London", "United Kingdom", 51.5072, -0.1276, "Europe/London"),
            new CityLocation("New York", "United States", 40.7128, -74.0060, "America/New_York"),
            new CityLocation("Tokyo", "Japan", 35.6762, 139.6503, "Asia/Tokyo"),
            new CityLocation("Singapore", "Singapore", 1.3521, 103.8198, "Asia/Singapore"),
            new CityLocation("Sydney", "Australia", -33.8688, 151.2093, "Australia/Sydney")
    );

    public String displayLabel() {
        if (country == null || country.isBlank()) {
            return name;
        }
        return name + ", " + country;
    }

    @Override
    public String toString() {
        return displayLabel();
    }
}
