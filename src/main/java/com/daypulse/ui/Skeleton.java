package com.daypulse.ui;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/**
 * Calm pulsing skeleton placeholder bar used while module data loads.
 */
public class Skeleton extends Region {

    private final FadeTransition pulse;

    public Skeleton(double width, double height) {
        setPrefSize(width, height);
        setMinHeight(height);
        setMaxWidth(width);
        getStyleClass().add("skeleton");

        pulse = new FadeTransition(Duration.millis(950), this);
        pulse.setFromValue(0.45);
        pulse.setToValue(0.92);
        pulse.setAutoReverse(true);
        pulse.setCycleCount(Animation.INDEFINITE);
    }

    public void start(boolean reduceMotion) {
        if (reduceMotion) {
            pulse.stop();
            setOpacity(0.65);
            return;
        }
        pulse.play();
    }

    public void stop() {
        pulse.stop();
        setOpacity(0.65);
    }
}
