package com.daypulse.vitality;

/**
 * Current state of the Deep Focus timer.
 */
public enum FocusPhase {
    IDLE("Ready"),
    FOCUS("Deep Focus"),
    SHORT_BREAK("Short Break"),
    LONG_BREAK("Long Break");

    private final String label;

    FocusPhase(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isBreak() {
        return this == SHORT_BREAK || this == LONG_BREAK;
    }
}
