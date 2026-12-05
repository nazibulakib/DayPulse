package com.daypulse.weather;

/**
 * Solar phase of the day computed from real sunrise/sunset times.
 */
public enum SkyPhase {
    NIGHT("Night"),
    DAWN("Dawn"),
    DAY("Daylight"),
    GOLDEN_HOUR("Golden Hour"),
    DUSK("Dusk");

    private final String label;

    SkyPhase(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
