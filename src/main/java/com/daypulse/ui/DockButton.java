package com.daypulse.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.function.BooleanSupplier;

/**
 * Minimalist icon button inside the floating dock with tooltip,
 * accessible labeling, active highlight state, and smooth hover magnification.
 */
public class DockButton extends Button {

    private final StackPane iconHolder = new StackPane();
    private Timeline scaleTimeline;
    private double currentTargetScale = 1.0;

    public DockButton(String accessibleName, String tooltipText, Node icon, BooleanSupplier reduceMotion) {
        getStyleClass().add("dock-btn");
        setFocusTraversable(true);
        setAccessibleText(accessibleName);

        iconHolder.setAlignment(Pos.CENTER);
        iconHolder.getChildren().add(icon);
        setGraphic(iconHolder);

        Tooltip tooltip = new Tooltip(tooltipText);
        tooltip.setShowDelay(Duration.millis(180));
        setTooltip(tooltip);

        MotionTokens.installPressScale(this, reduceMotion);
    }

    /**
     * Marks this dock button as the currently active workspace or overlay trigger.
     */
    public void setActive(boolean active) {
        if (active) {
            if (!getStyleClass().contains("dock-btn-active")) {
                getStyleClass().add("dock-btn-active");
            }
        } else {
            getStyleClass().remove("dock-btn-active");
        }
    }

    /**
     * Smoothly animates magnification and subtle vertical lift for macOS-style dock hover.
     */
    public void animateMagnification(double targetScale, boolean reduceMotion) {
        if (Math.abs(targetScale - currentTargetScale) < 0.001) {
            return;
        }
        currentTargetScale = targetScale;
        double liftY = -(targetScale - 1.0) * 14.0;

        if (scaleTimeline != null) {
            scaleTimeline.stop();
        }
        if (reduceMotion) {
            setScaleX(1.0);
            setScaleY(1.0);
            setTranslateY(0.0);
            return;
        }

        scaleTimeline = new Timeline(
                new KeyFrame(Duration.millis(140),
                        new KeyValue(scaleXProperty(), targetScale, Interpolator.EASE_OUT),
                        new KeyValue(scaleYProperty(), targetScale, Interpolator.EASE_OUT),
                        new KeyValue(translateYProperty(), liftY, Interpolator.EASE_OUT)
                )
        );
        scaleTimeline.play();
    }
}
