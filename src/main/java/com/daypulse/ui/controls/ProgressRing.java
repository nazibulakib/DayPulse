package com.daypulse.ui.controls;

import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;

/**
 * Vector progress and loading indicator supporting smooth spring-animated determinate rings and
 * indeterminate spinners driven on {@link FrameClock} only while visible.
 */
public class ProgressRing extends StackPane {

    private final DoubleProperty progress = new SimpleDoubleProperty(-1.0);
    private final DoubleProperty strokeWidth = new SimpleDoubleProperty(3.0);
    private final BooleanProperty showPercentLabel = new SimpleBooleanProperty(false);
    private final ObjectProperty<ModernSlider.AccentTone> accentTone =
            new SimpleObjectProperty<>(ModernSlider.AccentTone.ROSE);

    private final Arc trackArc = new Arc();
    private final Arc indicatorArc = new Arc();
    private final Label centerLabel = new Label();

    private final Motion.SpringValue progressSpring = new Motion.SpringValue(0.0, 22.0);
    private final FrameClock.FrameListener frameListener = this::onFrame;

    private double spinPhaseDeg;
    private boolean animating;

    public ProgressRing() {
        this(36.0);
    }

    public ProgressRing(double diameterPx) {
        double size = Math.max(16.0, diameterPx);
        getStyleClass().addAll("progress-ring", ModernSlider.AccentTone.ROSE.styleClass());
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
        setAccessibleRole(AccessibleRole.PROGRESS_INDICATOR);
        setAccessibleText("Progress indicator");

        trackArc.getStyleClass().add("progress-ring-track");
        trackArc.setManaged(false);
        trackArc.setType(ArcType.OPEN);
        trackArc.setStartAngle(0);
        trackArc.setLength(360);
        trackArc.setFill(null);
        trackArc.setStrokeLineCap(StrokeLineCap.ROUND);

        indicatorArc.getStyleClass().add("progress-ring-arc");
        indicatorArc.setManaged(false);
        indicatorArc.setType(ArcType.OPEN);
        indicatorArc.setStartAngle(90);
        indicatorArc.setLength(-90);
        indicatorArc.setFill(null);
        indicatorArc.setStrokeLineCap(StrokeLineCap.ROUND);

        centerLabel.getStyleClass().addAll("progress-ring-label", "type-11", "type-semibold", "tabular-nums");
        centerLabel.setVisible(false);
        centerLabel.setManaged(false);

        getChildren().addAll(trackArc, indicatorArc, centerLabel);

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });

        progress.addListener((obs, ov, nv) -> syncProgress(nv.doubleValue()));
        strokeWidth.addListener((obs, ov, nv) -> {
            updateStroke();
            requestLayout();
        });
        showPercentLabel.addListener((obs, ov, nv) -> updateLabelVisibility());
        visibleProperty().addListener((obs, ov, nv) -> syncAnimationLoop());
        sceneProperty().addListener((obs, ov, nv) -> syncAnimationLoop());

        updateStroke();
        syncProgress(progress.get());
    }

    /**
     * Pure helper: returns {@code -1.0} for indeterminate mode or a clamped value in {@code [0.0, 1.0]}.
     */
    public static double clampProgress(double value) {
        if (Double.isNaN(value) || value < 0.0) {
            return -1.0;
        }
        return Math.min(1.0, value);
    }

    /**
     * Pure helper: converts normalized progress in {@code [0.0, 1.0]} into clockwise sweep degrees.
     */
    public static double determinateSweepAngle(double clampedProgress) {
        double p = Math.max(0.0, Math.min(1.0, clampedProgress));
        return -360.0 * p;
    }

    public double getProgress() {
        return progress.get();
    }

    public void setProgress(double value) {
        progress.set(clampProgress(value));
    }

    public DoubleProperty progressProperty() {
        return progress;
    }

    public boolean isIndeterminate() {
        return progress.get() < 0.0;
    }

    public double getStrokeWidth() {
        return strokeWidth.get();
    }

    public void setStrokeWidth(double width) {
        strokeWidth.set(Math.max(1.5, width));
    }

    public DoubleProperty strokeWidthProperty() {
        return strokeWidth;
    }

    public boolean isShowPercentLabel() {
        return showPercentLabel.get();
    }

    public void setShowPercentLabel(boolean show) {
        showPercentLabel.set(show);
    }

    public BooleanProperty showPercentLabelProperty() {
        return showPercentLabel;
    }

    public ModernSlider.AccentTone getAccentTone() {
        return accentTone.get();
    }

    public void setAccentTone(ModernSlider.AccentTone tone) {
        accentTone.set(tone == null ? ModernSlider.AccentTone.ROSE : tone);
    }

    public ObjectProperty<ModernSlider.AccentTone> accentToneProperty() {
        return accentTone;
    }

    private void updateStroke() {
        double w = strokeWidth.get();
        trackArc.setStrokeWidth(w);
        indicatorArc.setStrokeWidth(w);
    }

    private void syncProgress(double rawValue) {
        double clamped = clampProgress(rawValue);
        if (clamped < 0.0) {
            updateLabelVisibility();
            syncAnimationLoop();
            if (Motion.isReduceMotion()) {
                indicatorArc.setStartAngle(90);
                indicatorArc.setLength(-220);
            }
            return;
        }
        if (Motion.isReduceMotion()) {
            progressSpring.snapTo(clamped);
            applyDeterminateVisual(clamped);
        } else {
            progressSpring.setTarget(clamped);
            syncAnimationLoop();
        }
        updateLabelVisibility();
    }

    private void updateLabelVisibility() {
        boolean show = showPercentLabel.get() && !isIndeterminate();
        centerLabel.setVisible(show);
        if (show) {
            int pct = (int) Math.round(Math.max(0.0, progress.get()) * 100.0);
            centerLabel.setText(pct + "%");
        }
    }

    private void syncAnimationLoop() {
        boolean visibleInScene = isVisible() && getScene() != null;
        boolean needsSpin = visibleInScene && isIndeterminate() && !Motion.isReduceMotion();
        boolean needsSpring = visibleInScene && !isIndeterminate() && !progressSpring.isSettled();
        if (needsSpin || needsSpring) {
            if (!animating) {
                animating = true;
                FrameClock.getInstance().register(frameListener);
            }
        } else if (animating) {
            animating = false;
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    private void onFrame(double dtSeconds, long nowNanos) {
        if (!isVisible() || getScene() == null) {
            syncAnimationLoop();
            return;
        }
        if (isIndeterminate()) {
            if (Motion.isReduceMotion()) {
                indicatorArc.setStartAngle(90);
                indicatorArc.setLength(-220);
                syncAnimationLoop();
                return;
            }
            spinPhaseDeg = (spinPhaseDeg - (dtSeconds * 260.0)) % 360.0;
            double breathe = 72.0 + 165.0 * (0.5 + 0.5 * Math.sin(nowNanos * 3.5e-9));
            indicatorArc.setStartAngle(spinPhaseDeg);
            indicatorArc.setLength(-breathe);
        } else {
            boolean moving = progressSpring.step(dtSeconds);
            applyDeterminateVisual(progressSpring.getValue());
            if (!moving) {
                syncAnimationLoop();
            }
        }
    }

    private void applyDeterminateVisual(double val) {
        indicatorArc.setStartAngle(90.0);
        indicatorArc.setLength(determinateSweepAngle(val));
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        double w = getWidth();
        double h = getHeight();
        double cx = w / 2.0;
        double cy = h / 2.0;
        double radius = Math.max(4.0, (Math.min(w, h) - strokeWidth.get() - 2.0) / 2.0);

        trackArc.setCenterX(cx);
        trackArc.setCenterY(cy);
        trackArc.setRadiusX(radius);
        trackArc.setRadiusY(radius);

        indicatorArc.setCenterX(cx);
        indicatorArc.setCenterY(cy);
        indicatorArc.setRadiusX(radius);
        indicatorArc.setRadiusY(radius);

        if (centerLabel.isVisible()) {
            double lw = centerLabel.prefWidth(-1);
            double lh = centerLabel.prefHeight(-1);
            centerLabel.resizeRelocate(cx - lw / 2.0, cy - lh / 2.0, lw, lh);
        }
    }
}
