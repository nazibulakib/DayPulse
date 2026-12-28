package com.daypulse.model;

/**
 * Playback state machine states exposed by {@link PlayerEngine}.
 */
public enum PlayerState {
    IDLE("Idle"),
    LOADING("Loading"),
    PLAYING("Playing"),
    PAUSED("Paused"),
    BUFFERING("Buffering"),
    ERROR("Error");

    private final String label;

    PlayerState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
