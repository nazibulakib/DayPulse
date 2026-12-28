package com.daypulse.model;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * Observable accessibility preference controlling animations and ambient effects.
 */
public final class MotionSettings {

    private final BooleanProperty reduceMotion = new SimpleBooleanProperty(false);

    public boolean isReduceMotion() {
        return reduceMotion.get();
    }

    public void setReduceMotion(boolean value) {
        reduceMotion.set(value);
    }

    public BooleanProperty reduceMotionProperty() {
        return reduceMotion;
    }
}
