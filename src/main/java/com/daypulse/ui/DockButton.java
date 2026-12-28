package com.daypulse.ui;

import javafx.geometry.Pos;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;

import java.util.function.BooleanSupplier;

/**
 * Minimalist icon button inside the floating dock with tooltip, accessible labeling,
 * active pill label expansion, and spring-based hover magnification driven on {@link FrameClock}.
 */
public class DockButton extends Button {

    private final StackPane iconHolder = new StackPane();
    private final Label shortLabel = new Label();
    private final HBox contentRow = new HBox(6);
    private final boolean hasShortLabel;
    private final Motion.SpringValue scaleSpring = new Motion.SpringValue(1.0, 28.0);
    private final FrameClock.FrameListener frameListener = this::onFrame;

    private double currentTargetScale = 1.0;
    private boolean animating = false;

    public DockButton(String accessibleName, String tooltipText, Node icon, BooleanSupplier reduceMotion) {
        this(null, accessibleName, tooltipText, icon, reduceMotion);
    }

    public DockButton(
            String shortLabelText,
            String accessibleName,
            String tooltipText,
            Node icon,
            BooleanSupplier reduceMotion) {
        this.hasShortLabel = shortLabelText != null && !shortLabelText.isBlank();
        getStyleClass().add("dock-btn");
        if (hasShortLabel) {
            getStyleClass().add("dock-btn-labeled");
        }
        setFocusTraversable(true);
        setAccessibleText(accessibleName);
        setMinSize(40, 40);
        setPrefSize(40, 40);
        setMaxHeight(40);

        iconHolder.setAlignment(Pos.CENTER);
        iconHolder.getChildren().add(icon);

        shortLabel.setText(hasShortLabel ? shortLabelText : "");
        shortLabel.getStyleClass().addAll("dock-btn-label", "type-12", "type-semibold");
        shortLabel.setMinWidth(USE_PREF_SIZE);
        shortLabel.setVisible(false);
        shortLabel.setManaged(false);

        contentRow.setAlignment(Pos.CENTER);
        contentRow.getChildren().addAll(iconHolder, shortLabel);
        setGraphic(contentRow);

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
     * Marks this dock button as the currently active workspace or overlay trigger,
     * expanding its compact pill to show its short workspace label when active.
     */
    public void setActive(boolean active) {
        if (active) {
            if (!getStyleClass().contains("dock-btn-active")) {
                getStyleClass().add("dock-btn-active");
            }
            if (hasShortLabel) {
                shortLabel.setVisible(true);
                shortLabel.setManaged(true);
                setMinWidth(USE_PREF_SIZE);
                setPrefWidth(USE_COMPUTED_SIZE);
            }
        } else {
            getStyleClass().remove("dock-btn-active");
            if (hasShortLabel) {
                shortLabel.setVisible(false);
                shortLabel.setManaged(false);
                setMinWidth(40);
                setPrefWidth(40);
            }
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
