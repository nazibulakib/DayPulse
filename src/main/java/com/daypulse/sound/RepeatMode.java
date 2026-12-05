package com.daypulse.sound;

/**
 * Queue repeat behavior.
 */
public enum RepeatMode {
    OFF("Repeat Off"),
    ALL("Repeat All"),
    ONE("Repeat One");

    private final String label;

    RepeatMode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public RepeatMode next() {
        return switch (this) {
            case OFF -> ALL;
            case ALL -> ONE;
            case ONE -> OFF;
        };
    }
}
