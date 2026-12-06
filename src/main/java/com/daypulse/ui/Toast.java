package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

/**
 * Non-intrusive floating toast message shown for status updates or transient errors.
 */
public class Toast extends HBox {

    private final Label messageLabel = new Label();
    private SequentialTransition activeTransition;

    public Toast() {
        setAlignment(Pos.CENTER);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        setMouseTransparent(true);
        setOpacity(0.0);
        setVisible(false);
        getStyleClass().add("toast");

        messageLabel.getStyleClass().add("type-12");
        getChildren().add(messageLabel);
    }

    /**
     * Displays a transient message near the top of the shell.
     */
    public void show(String message, boolean reduceMotion) {
        if (activeTransition != null) {
            activeTransition.stop();
        }
        messageLabel.setText(message);
        setVisible(true);

        boolean reduced = reduceMotion || Motion.isReduceMotion();
        Motion.enableSpeedCache(this);
        Duration fadeDuration = reduced ? Motion.INSTANT : Motion.FAST;
        FadeTransition fadeIn = new FadeTransition(fadeDuration, this);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.setInterpolator(Motion.DECELERATE);

        PauseTransition hold = new PauseTransition(Duration.seconds(2.2));

        FadeTransition fadeOut = new FadeTransition(fadeDuration, this);
        fadeOut.setFromValue(1.0);
        fadeOut.setToValue(0.0);
        fadeOut.setInterpolator(Motion.ACCELERATE);

        activeTransition = new SequentialTransition(fadeIn, hold, fadeOut);
        activeTransition.setOnFinished(e -> {
            setVisible(false);
            Motion.clearSpeedCache(this);
        });
        activeTransition.play();
    }
}
