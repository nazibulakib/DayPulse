package com.daypulse.sound;

/**
 * Sorting strategies supported across Radio Browser and Curated station catalogs.
 */
public enum StationSort {
    VOTES("Votes", "votes"),
    POPULARITY("Popularity", "clickcount"),
    BITRATE("Bitrate", "bitrate");

    private final String label;
    private final String radioBrowserOrder;

    StationSort(String label, String radioBrowserOrder) {
        this.label = label;
        this.radioBrowserOrder = radioBrowserOrder;
    }

    public String getLabel() {
        return label;
    }

    public String getRadioBrowserOrder() {
        return radioBrowserOrder;
    }

    @Override
    public String toString() {
        return label;
    }
}
