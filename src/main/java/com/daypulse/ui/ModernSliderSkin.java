package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ScaleTransition;
import javafx.beans.value.ChangeListener;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.SkinBase;
import javafx.scene.control.Slider;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom {@link SkinBase} implementation for {@link ModernSlider}: rounded track, accent gradient fill,
 * soft glow thumb that scales smoothly on hover and drag, live tracking value bubble, spring-driven
 * programmatic transitions, optional snap tick marks/labels, vertical zero line, and full RTL safety.
 */
public class ModernSliderSkin extends SkinBase<Slider> {

    private static final double THUMB_SIZE = 16.0;
    private static final double TRACK_THICKNESS = 6.0;

    private final Region track = new Region();
    private final Region fill = new Region();
    private final Region zeroLine = new Region();
    private final StackPane thumb = new StackPane();
    private final StackPane thumbGlow = new StackPane();
    private final Label bubbleLabel = new Label();
    private final StackPane bubble = new StackPane(bubbleLabel);
    private final Pane tickLayer = new Pane();
    private final List<Region> tickMarks = new ArrayList<>();
    private final List<Label> tickLabels = new ArrayList<>();

    private final Motion.SpringValue renderedRatioSpring = new Motion.SpringValue(0.0, 26.0);
    private final FrameClock.FrameListener springFrameListener = this::onSpringTick;

    private boolean dragging = false;
    private boolean hovered = false;
    private boolean bubbleVisible = false;
    private boolean programmaticTweenRequested = false;

    private double lastTrackStart = 0.0;
    private double lastTrackLength = 100.0;
    private double lastLayoutX = 0.0;
    private double lastLayoutY = 0.0;
    private double lastLayoutW = 0.0;
    private double lastLayoutH = 0.0;
    private boolean hasLayoutBounds = false;
    private String lastBubbleText = "";
    private ScaleTransition activeThumbScale;
    private FadeTransition activeGlowFade;
    private FadeTransition activeBubbleFade;

    private final ChangeListener<Number> valueListener;
    private final ChangeListener<Object> layoutInvalidationListener;

    public ModernSliderSkin(Slider control) {
        super(control);

        track.getStyleClass().add("ms-track");
        track.setManaged(false);
        fill.getStyleClass().add("ms-fill");
        fill.setManaged(false);
        zeroLine.getStyleClass().add("ms-zero-line");
        zeroLine.setVisible(false);
        zeroLine.setManaged(false);

        tickLayer.setManaged(false);
        tickLayer.setMouseTransparent(true);

        thumbGlow.getStyleClass().add("ms-thumb-glow");
        thumbGlow.setMouseTransparent(true);
        thumbGlow.setOpacity(0.0);

        thumb.getStyleClass().add("ms-thumb");
        thumb.setManaged(false);
        thumb.setPrefSize(THUMB_SIZE, THUMB_SIZE);
        thumb.setMaxSize(THUMB_SIZE, THUMB_SIZE);
        thumb.getChildren().add(thumbGlow);

        bubbleLabel.getStyleClass().addAll("ms-bubble-label", "type-12");
        bubbleLabel.setMinWidth(Region.USE_PREF_SIZE);
        bubble.getStyleClass().add("ms-bubble");
        bubble.setManaged(false);
        bubble.setMouseTransparent(true);
        bubble.setOpacity(0.0);

        getChildren().addAll(tickLayer, track, zeroLine, fill, thumb, bubble);

        renderedRatioSpring.snapTo(normalizedValue());

        valueListener = (obs, ov, nv) -> onControlValueChanged();
        layoutInvalidationListener = (obs, ov, nv) -> {
            rebuildTicks();
            getSkinnable().requestLayout();
        };

        control.valueProperty().addListener(valueListener);
        control.minProperty().addListener(layoutInvalidationListener);
        control.maxProperty().addListener(layoutInvalidationListener);
        control.orientationProperty().addListener(layoutInvalidationListener);
        control.nodeOrientationProperty().addListener(layoutInvalidationListener);
        control.showTickMarksProperty().addListener(layoutInvalidationListener);
        control.showTickLabelsProperty().addListener(layoutInvalidationListener);
        control.majorTickUnitProperty().addListener(layoutInvalidationListener);

        if (control instanceof ModernSlider) {
            ModernSlider ms = (ModernSlider) control;
            ms.eqCenterZeroProperty().addListener(layoutInvalidationListener);
            ms.valueSuffixProperty().addListener(layoutInvalidationListener);
            ms.showValueBubbleProperty().addListener(layoutInvalidationListener);
        }

        control.addEventHandler(MouseEvent.MOUSE_ENTERED, e -> {
            hovered = true;
            syncThumbEmphasis();
        });
        control.addEventHandler(MouseEvent.MOUSE_EXITED, e -> {
            hovered = false;
            syncThumbEmphasis();
        });
        control.addEventHandler(MouseEvent.MOUSE_PRESSED, this::handleMousePressed);
        control.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::handleMouseDragged);
        control.addEventHandler(MouseEvent.MOUSE_RELEASED, this::handleMouseReleased);
        control.addEventHandler(KeyEvent.KEY_PRESSED, this::handleKeyPressed);

        rebuildTicks();
    }

    public void beginProgrammaticTween() {
        programmaticTweenRequested = true;
    }

    private void onControlValueChanged() {
        double targetRatio = normalizedValue();
        updateBubbleText();
        if (dragging || !programmaticTweenRequested || Motion.isReduceMotion() || getSkinnable().isDisabled()) {
            programmaticTweenRequested = false;
            renderedRatioSpring.snapTo(targetRatio);
            FrameClock.getInstance().unregister(springFrameListener);
            repositionDynamicParts();
        } else {
            programmaticTweenRequested = false;
            renderedRatioSpring.setTarget(targetRatio);
            FrameClock.getInstance().register(springFrameListener);
        }
    }

    private void onSpringTick(double dt, long nowNanos) {
        if (getSkinnable() == null) {
            FrameClock.getInstance().unregister(springFrameListener);
            return;
        }
        boolean active = renderedRatioSpring.step(dt);
        repositionDynamicParts();
        if (!active) {
            FrameClock.getInstance().unregister(springFrameListener);
        }
    }

    private void handleMousePressed(MouseEvent e) {
        Slider s = getSkinnable();
        if (s == null || s.isDisabled()) {
            return;
        }
        s.requestFocus();
        dragging = true;
        s.setValueChanging(true);
        programmaticTweenRequested = false;
        syncThumbEmphasis();
        syncBubbleVisibility(true);
        applyCoordinate(e.getX(), e.getY());
        e.consume();
    }

    private void handleMouseDragged(MouseEvent e) {
        Slider s = getSkinnable();
        if (s == null || s.isDisabled() || !dragging) {
            return;
        }
        applyCoordinate(e.getX(), e.getY());
        e.consume();
    }

    private void handleMouseReleased(MouseEvent e) {
        if (!dragging) {
            return;
        }
        dragging = false;
        Slider s = getSkinnable();
        if (s != null) {
            s.setValueChanging(false);
        }
        syncThumbEmphasis();
        syncBubbleVisibility(false);
        e.consume();
    }

    private void handleKeyPressed(KeyEvent e) {
        if (getSkinnable() instanceof ModernSlider) {
            ModernSlider ms = (ModernSlider) getSkinnable();
            if (ms.handleKey(e.getCode())) {
                e.consume();
            }
        }
    }

    private void applyCoordinate(double x, double y) {
        Slider s = getSkinnable();
        boolean vertical = s.getOrientation() == Orientation.VERTICAL;
        boolean rtl = !vertical && s.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
        double pos = vertical ? y : x;
        double ratio = ModernSlider.computeRatioForCoordinate(pos, lastTrackStart, lastTrackLength, s.getOrientation(), rtl);
        double raw = s.getMin() + ratio * (s.getMax() - s.getMin());
        double clamped = ModernSlider.snapAndClamp(
                raw, s.getMin(), s.getMax(), s.isSnapToTicks(), s.getMajorTickUnit(), s.getMinorTickCount());
        s.setValue(clamped);
    }

    private double normalizedValue() {
        Slider s = getSkinnable();
        if (s == null || s.getMax() <= s.getMin()) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, (s.getValue() - s.getMin()) / (s.getMax() - s.getMin())));
    }

    private void syncThumbEmphasis() {
        boolean active = (dragging || hovered) && !getSkinnable().isDisabled();
        double targetScale = dragging ? 1.24 : (hovered ? 1.14 : 1.0);
        double glowOpacity = dragging ? 0.55 : (hovered ? 0.28 : 0.0);

        if (Motion.isReduceMotion()) {
            thumb.setScaleX(active ? targetScale : 1.0);
            thumb.setScaleY(active ? targetScale : 1.0);
            thumbGlow.setOpacity(glowOpacity);
            return;
        }
        if (activeThumbScale != null) {
            activeThumbScale.stop();
        }
        ScaleTransition st = new ScaleTransition(Motion.FAST, thumb);
        st.setToX(targetScale);
        st.setToY(targetScale);
        st.setInterpolator(Motion.DECELERATE);
        activeThumbScale = st;
        st.play();

        if (activeGlowFade != null) {
            activeGlowFade.stop();
        }
        FadeTransition ft = new FadeTransition(Motion.FAST, thumbGlow);
        ft.setToValue(glowOpacity);
        ft.setInterpolator(Motion.DECELERATE);
        activeGlowFade = ft;
        ft.play();
    }

    private void syncBubbleVisibility(boolean show) {
        boolean allowed = true;
        if (getSkinnable() instanceof ModernSlider) {
            allowed = ((ModernSlider) getSkinnable()).isShowValueBubble();
        }
        boolean target = show && allowed && !getSkinnable().isDisabled();
        if (target == bubbleVisible) {
            return;
        }
        bubbleVisible = target;
        updateBubbleText();
        repositionDynamicParts();
        if (Motion.isReduceMotion()) {
            bubble.setOpacity(target ? 1.0 : 0.0);
            return;
        }
        if (activeBubbleFade != null) {
            activeBubbleFade.stop();
        }
        FadeTransition ft = new FadeTransition(Motion.FAST, bubble);
        ft.setToValue(target ? 1.0 : 0.0);
        ft.setInterpolator(target ? Motion.DECELERATE : Motion.ACCELERATE);
        activeBubbleFade = ft;
        ft.play();
    }

    private void updateBubbleText() {
        Slider s = getSkinnable();
        if (s == null) {
            return;
        }
        String text;
        if (s instanceof ModernSlider) {
            text = ((ModernSlider) s).formatValueText(s.getValue());
        } else {
            text = String.valueOf(Math.round(s.getValue()));
        }
        if (!text.equals(lastBubbleText)) {
            lastBubbleText = text;
            bubbleLabel.setText(text);
        }
    }

    private void rebuildTicks() {
        tickMarks.clear();
        tickLabels.clear();
        tickLayer.getChildren().clear();

        Slider s = getSkinnable();
        if (s == null || (!s.isShowTickMarks() && !s.isShowTickLabels())) {
            return;
        }
        double min = s.getMin();
        double max = s.getMax();
        double major = s.getMajorTickUnit() > 0 ? s.getMajorTickUnit() : Math.max(1.0, (max - min) / 4.0);
        int steps = (int) Math.min(24, Math.floor((max - min) / major));
        for (int i = 0; i <= steps; i++) {
            double v = Math.min(max, min + i * major);
            if (s.isShowTickMarks()) {
                Region tick = new Region();
                tick.getStyleClass().add("ms-tick");
                tickMarks.add(tick);
                tickLayer.getChildren().add(tick);
            }
            if (s.isShowTickLabels()) {
                String text;
                if (s instanceof ModernSlider) {
                    text = ((ModernSlider) s).formatValueText(v);
                } else {
                    text = String.valueOf(Math.round(v));
                }
                Label lbl = new Label(text);
                lbl.getStyleClass().addAll("ms-tick-label", "type-12");
                lbl.setAlignment(Pos.CENTER);
                tickLabels.add(lbl);
                tickLayer.getChildren().add(lbl);
            }
        }
    }

    @Override
    protected void layoutChildren(double x, double y, double w, double h) {
        this.lastLayoutX = x;
        this.lastLayoutY = y;
        this.lastLayoutW = w;
        this.lastLayoutH = h;
        this.hasLayoutBounds = w > 0.0 && h > 0.0;

        Slider s = getSkinnable();
        boolean vertical = s.getOrientation() == Orientation.VERTICAL;
        if (!vertical) {
            double hasTicks = (s.isShowTickMarks() || s.isShowTickLabels()) ? 14.0 : 0.0;
            double trackStart = x + THUMB_SIZE * 0.5;
            double trackLen = Math.max(24.0, w - THUMB_SIZE);
            double cy = snapPositionY(y + (h - hasTicks) * 0.5);
            lastTrackStart = trackStart;
            lastTrackLength = trackLen;
            track.resizeRelocate(trackStart, cy - TRACK_THICKNESS * 0.5, trackLen, TRACK_THICKNESS);
            layoutTicksHorizontal(trackStart, trackLen, cy + THUMB_SIZE * 0.5 + 2.0, s);
        } else {
            boolean showLabels = s.isShowTickLabels();
            double labelOffset = showLabels ? 26.0 : 0.0;
            double cx = snapPositionX(x + (w - labelOffset) * 0.5 + labelOffset * 0.5);
            double trackTop = y + THUMB_SIZE * 0.5;
            double trackLen = Math.max(24.0, h - THUMB_SIZE);
            lastTrackStart = trackTop;
            lastTrackLength = trackLen;
            track.resizeRelocate(cx - TRACK_THICKNESS * 0.5, trackTop, TRACK_THICKNESS, trackLen);
            layoutTicksVertical(cx, trackTop, trackLen, s);
        }
        repositionDynamicParts();
    }

    private void repositionDynamicParts() {
        Slider s = getSkinnable();
        if (!hasLayoutBounds || s == null) {
            return;
        }
        double x = lastLayoutX;
        double y = lastLayoutY;
        double w = lastLayoutW;
        double h = lastLayoutH;
        boolean vertical = s.getOrientation() == Orientation.VERTICAL;
        boolean rtl = !vertical && s.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
        boolean eqZero = false;
        if (s instanceof ModernSlider) {
            eqZero = ((ModernSlider) s).isEqCenterZero();
        }
        double ratio = renderedRatioSpring.getValue();

        if (!vertical) {
            double hasTicks = (s.isShowTickMarks() || s.isShowTickLabels()) ? 14.0 : 0.0;
            double trackStart = x + THUMB_SIZE * 0.5;
            double trackLen = Math.max(24.0, w - THUMB_SIZE);
            double cy = snapPositionY(y + (h - hasTicks) * 0.5);

            double filledLen = ratio * trackLen;
            double fillX = rtl ? (trackStart + trackLen - filledLen) : trackStart;
            fill.resizeRelocate(fillX, cy - TRACK_THICKNESS * 0.5, filledLen, TRACK_THICKNESS);

            double visualPos = rtl ? (trackStart + trackLen - filledLen) : (trackStart + filledLen);
            double thumbX = snapPositionX(visualPos - THUMB_SIZE * 0.5);
            double thumbY = snapPositionY(cy - THUMB_SIZE * 0.5);
            thumb.resizeRelocate(thumbX, thumbY, THUMB_SIZE, THUMB_SIZE);
            zeroLine.setVisible(false);

            if (bubbleVisible || bubble.getOpacity() > 0.005) {
                double bw = Math.max(42.0, bubbleLabel.prefWidth(-1) + 18.0);
                double bh = 22.0;
                double bx = Math.max(0.0, Math.min(x + w - bw, visualPos - bw * 0.5));
                double by = thumbY - bh - 6.0;
                bubble.resizeRelocate(bx, by, bw, bh);
            }
        } else {
            boolean showLabels = s.isShowTickLabels();
            double labelOffset = showLabels ? 26.0 : 0.0;
            double cx = snapPositionX(x + (w - labelOffset) * 0.5 + labelOffset * 0.5);
            double trackTop = y + THUMB_SIZE * 0.5;
            double trackLen = Math.max(24.0, h - THUMB_SIZE);

            double thumbCenterY = trackTop + (1.0 - ratio) * trackLen;
            if (eqZero) {
                double zeroRatio = s.getMax() > s.getMin()
                        ? Math.max(0.0, Math.min(1.0, (0.0 - s.getMin()) / (s.getMax() - s.getMin())))
                        : 0.5;
                double zeroY = trackTop + (1.0 - zeroRatio) * trackLen;
                zeroLine.setVisible(true);
                zeroLine.resizeRelocate(cx - 10.0, zeroY - 0.5, 20.0, 1.5);
                double fillTop = Math.min(zeroY, thumbCenterY);
                double fillHeight = Math.abs(thumbCenterY - zeroY);
                fill.resizeRelocate(cx - TRACK_THICKNESS * 0.5, fillTop, TRACK_THICKNESS, fillHeight);
            } else {
                zeroLine.setVisible(false);
                double fillHeight = ratio * trackLen;
                fill.resizeRelocate(cx - TRACK_THICKNESS * 0.5, trackTop + trackLen - fillHeight, TRACK_THICKNESS, fillHeight);
            }

            double thumbX = snapPositionX(cx - THUMB_SIZE * 0.5);
            double thumbY = snapPositionY(thumbCenterY - THUMB_SIZE * 0.5);
            thumb.resizeRelocate(thumbX, thumbY, THUMB_SIZE, THUMB_SIZE);

            if (bubbleVisible || bubble.getOpacity() > 0.005) {
                double bw = Math.max(38.0, bubbleLabel.prefWidth(-1) + 14.0);
                double bh = 22.0;
                bubble.resizeRelocate(thumbX + THUMB_SIZE + 8.0, thumbCenterY - bh * 0.5, bw, bh);
            }
        }
    }

    private void layoutTicksHorizontal(double trackStart, double trackLen, double tickTop, Slider s) {
        double min = s.getMin();
        double max = s.getMax();
        double major = s.getMajorTickUnit() > 0 ? s.getMajorTickUnit() : Math.max(1.0, (max - min) / 4.0);
        boolean rtl = s.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
        int count = Math.max(tickMarks.size(), tickLabels.size());
        for (int i = 0; i < count; i++) {
            double v = Math.min(max, min + i * major);
            double r = max > min ? (v - min) / (max - min) : 0.0;
            double tx = trackStart + (rtl ? (1.0 - r) : r) * trackLen;
            if (i < tickMarks.size()) {
                tickMarks.get(i).resizeRelocate(tx - 0.5, tickTop, 1.5, 5.0);
            }
            if (i < tickLabels.size()) {
                Label lbl = tickLabels.get(i);
                double lw = lbl.prefWidth(-1);
                lbl.resizeRelocate(tx - lw * 0.5, tickTop + 6.0, lw, 14.0);
            }
        }
    }

    private void layoutTicksVertical(double cx, double trackTop, double trackLen, Slider s) {
        double min = s.getMin();
        double max = s.getMax();
        double major = s.getMajorTickUnit() > 0 ? s.getMajorTickUnit() : Math.max(1.0, (max - min) / 4.0);
        int count = Math.max(tickMarks.size(), tickLabels.size());
        for (int i = 0; i < count; i++) {
            double v = Math.min(max, min + i * major);
            double r = max > min ? (v - min) / (max - min) : 0.0;
            double ty = trackTop + (1.0 - r) * trackLen;
            if (i < tickMarks.size()) {
                tickMarks.get(i).resizeRelocate(cx - 11.0, ty - 0.5, 5.0, 1.5);
            }
            if (i < tickLabels.size()) {
                Label lbl = tickLabels.get(i);
                double lw = lbl.prefWidth(-1);
                lbl.resizeRelocate(cx - 14.0 - lw, ty - 7.0, lw, 14.0);
            }
        }
    }

    @Override
    protected double computePrefWidth(double height, double topInset, double rightInset, double bottomInset, double leftInset) {
        if (getSkinnable().getOrientation() == Orientation.VERTICAL) {
            return leftInset + rightInset + (getSkinnable().isShowTickLabels() ? 58.0 : 32.0);
        }
        return leftInset + rightInset + 180.0;
    }

    @Override
    protected double computePrefHeight(double width, double topInset, double rightInset, double bottomInset, double leftInset) {
        if (getSkinnable().getOrientation() == Orientation.VERTICAL) {
            return topInset + bottomInset + 120.0;
        }
        boolean hasTicks = getSkinnable().isShowTickMarks() || getSkinnable().isShowTickLabels();
        return topInset + bottomInset + (hasTicks ? 38.0 : 26.0);
    }

    @Override
    public void dispose() {
        FrameClock.getInstance().unregister(springFrameListener);
        Slider s = getSkinnable();
        if (s != null) {
            s.valueProperty().removeListener(valueListener);
            s.minProperty().removeListener(layoutInvalidationListener);
            s.maxProperty().removeListener(layoutInvalidationListener);
            s.orientationProperty().removeListener(layoutInvalidationListener);
            s.nodeOrientationProperty().removeListener(layoutInvalidationListener);
            s.showTickMarksProperty().removeListener(layoutInvalidationListener);
            s.showTickLabelsProperty().removeListener(layoutInvalidationListener);
            s.majorTickUnitProperty().removeListener(layoutInvalidationListener);
            if (s instanceof ModernSlider) {
                ModernSlider ms = (ModernSlider) s;
                ms.eqCenterZeroProperty().removeListener(layoutInvalidationListener);
                ms.valueSuffixProperty().removeListener(layoutInvalidationListener);
                ms.showValueBubbleProperty().removeListener(layoutInvalidationListener);
            }
        }
        getChildren().clear();
        super.dispose();
    }
}
