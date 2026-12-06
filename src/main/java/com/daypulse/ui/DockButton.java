package com.daypulse.ui;

import com.daypulse.ui.controls.ModernTooltip;
import javafx.geometry.Pos;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;

import java.util.function.BooleanSupplier;

/**
 * Minimalist icon button inside the floating dock with tooltip, accessible labeling,
 * active highlight state, and spring-based hover magnification driven on {@link FrameClock}.
 */
public class DockButton extends Button {

    private final StackPane iconHolder = new StackPane();
    private final Motion.SpringValue scaleSpring = new Motion.SpringValue(1.0, 28.0);
    private final FrameClock.FrameListener frameListener = this::onFrame;

    private double currentTargetScale = 1.0;
    private boolean animating = false;

    public DockButton(String accessibleName, String tooltipText, Node icon, BooleanSupplier reduceMotion) {
        getStyleClass().add("dock-btn");
        setFocusTraversable(true);
        setAccessibleText(accessibleName);

        iconHolder.setAlignment(Pos.CENTER);
        iconHolder.getChildren().add(icon);
        setGraphic(iconHolder);

        Tooltip tooltip = ModernTooltip.create(tooltipText);
        setTooltip(tooltip);

        MotionTokens.installPressScale(this, reduceMotion);

        sceneProperty().addListener((obs, ov, nv) -> {
            if (nv == null) {
                stopLoop();
            }
        });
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
     * Smoothly animates magnification and vertical lift using a critically damped spring
     * for responsive zero-overshoot dock physics.
     */
    public void animateMagnification(double targetScale, boolean reduceMotion) {
        if (reduceMotion || Motion.isReduceMotion()) {
            currentTargetScale = 1.0;
            scaleSpring.snapTo(1.0);
            stopLoop();
            setScaleX(1.0);
            setScaleY(1.0);
            setTranslateY(0.0);
            setCache(false);
            setCacheHint(CacheHint.DEFAULT);
            return;
        }
        if (Math.abs(targetScale - currentTargetScale) < 0.001) {
            return;
        }
        currentTargetScale = targetScale;
        scaleSpring.setTarget(targetScale);
        setCache(true);
        setCacheHint(CacheHint.QUALITY);
        startLoop();
    }

    private void startLoop() {
        if (!animating && getScene() != null) {
            animating = true;
            FrameClock.getInstance().register(frameListener);
        }
    }

    private void stopLoop() {
        if (animating) {
            animating = false;
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    private void onFrame(double dtSeconds, long nowNanos) {
        boolean moving = scaleSpring.step(dtSeconds);
        double scale = scaleSpring.getValue();
        double liftY = -(scale - 1.0) * 14.0;
        setScaleX(scale);
        setScaleY(scale);
        setTranslateY(liftY);
        if (!moving) {
            stopLoop();
            if (Math.abs(scale - 1.0) < 0.002) {
                setScaleX(1.0);
                setScaleY(1.0);
                setTranslateY(0.0);
                setCache(false);
                setCacheHint(CacheHint.DEFAULT);
            }
        }
    }
}
