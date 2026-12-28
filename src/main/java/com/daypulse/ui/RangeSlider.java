package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ScaleTransition;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ChangeListener;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Orientation;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.Skin;
import javafx.scene.control.SkinBase;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.Locale;

/**
 * Dual-thumb {@link RangeSlider} control for selecting bounded numeric intervals
 * (such as DayPulse's comfortable outdoor temperature window). Enforces {@code min <= low <= high - minGap <= max},
 * supports keyboard stepping for the active thumb, hover/drag scaling bubbles, disabled state, and RTL layout.
 */
public class RangeSlider extends Control {

    private final DoubleProperty min = new SimpleDoubleProperty(0.0);
    private final DoubleProperty max = new SimpleDoubleProperty(45.0);
    private final DoubleProperty lowValue = new SimpleDoubleProperty(18.0);
    private final DoubleProperty highValue = new SimpleDoubleProperty(26.0);
    private final DoubleProperty minGap = new SimpleDoubleProperty(1.0);
    private final DoubleProperty snapStep = new SimpleDoubleProperty(1.0);
    private final StringProperty unitSuffix = new SimpleStringProperty("°C");
    private final ObjectProperty<ModernSlider.AccentTone> accentTone =
            new SimpleObjectProperty<>(ModernSlider.AccentTone.AMBER);

    public RangeSlider() {
        this(0.0, 45.0, 18.0, 26.0);
    }

    public RangeSlider(double minVal, double maxVal, double initialLow, double initialHigh) {
        getStyleClass().addAll("range-slider", ModernSlider.AccentTone.AMBER.styleClass());
        setFocusTraversable(true);

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });

        min.set(minVal);
        max.set(Math.max(minVal + 1.0, maxVal));
        setRange(initialLow, initialHigh);

        lowValue.addListener((obs, ov, nv) -> {
            double clamped = clampLow(nv.doubleValue());
            if (Math.abs(clamped - nv.doubleValue()) > 1e-6) {
                lowValue.set(clamped);
            }
        });
        highValue.addListener((obs, ov, nv) -> {
            double clamped = clampHigh(nv.doubleValue());
            if (Math.abs(clamped - nv.doubleValue()) > 1e-6) {
                highValue.set(clamped);
            }
        });
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new RangeSliderSkin(this);
    }

    public double getMin() {
        return min.get();
    }

    public void setMin(double value) {
        min.set(value);
        setRange(getLowValue(), getHighValue());
    }

    public DoubleProperty minProperty() {
        return min;
    }

    public double getMax() {
        return max.get();
    }

    public void setMax(double value) {
        max.set(value);
        setRange(getLowValue(), getHighValue());
    }

    public DoubleProperty maxProperty() {
        return max;
    }

    public double getLowValue() {
        return lowValue.get();
    }

    public void setLowValue(double value) {
        lowValue.set(clampLow(value));
    }

    public DoubleProperty lowValueProperty() {
        return lowValue;
    }

    public double getHighValue() {
        return highValue.get();
    }

    public void setHighValue(double value) {
        highValue.set(clampHigh(value));
    }

    public DoubleProperty highValueProperty() {
        return highValue;
    }

    public double getMinGap() {
        return minGap.get();
    }

    public void setMinGap(double gap) {
        minGap.set(Math.max(0.0, gap));
        setRange(getLowValue(), getHighValue());
    }

    public DoubleProperty minGapProperty() {
        return minGap;
    }

    public double getSnapStep() {
        return snapStep.get();
    }

    public void setSnapStep(double step) {
        snapStep.set(Math.max(0.0, step));
    }

    public DoubleProperty snapStepProperty() {
        return snapStep;
    }

    public String getUnitSuffix() {
        return unitSuffix.get();
    }

    public void setUnitSuffix(String suffix) {
        unitSuffix.set(suffix != null ? suffix : "");
    }

    public StringProperty unitSuffixProperty() {
        return unitSuffix;
    }

    public ModernSlider.AccentTone getAccentTone() {
        return accentTone.get();
    }

    public void setAccentTone(ModernSlider.AccentTone tone) {
        accentTone.set(tone == null ? ModernSlider.AccentTone.AMBER : tone);
    }

    public ObjectProperty<ModernSlider.AccentTone> accentToneProperty() {
        return accentTone;
    }

    public void setRange(double low, double high) {
        double loBound = getMin();
        double hiBound = getMax();
        double gap = Math.min(getMinGap(), Math.max(0.0, hiBound - loBound));
        double snappedLow = snap(Math.max(loBound, Math.min(hiBound - gap, low)));
        double snappedHigh = snap(Math.max(snappedLow + gap, Math.min(hiBound, high)));
        lowValue.set(snappedLow);
        highValue.set(snappedHigh);
    }

    public double clampLow(double candidate) {
        double loBound = getMin();
        double maxAllowed = Math.max(loBound, getHighValue() - getMinGap());
        return snap(Math.max(loBound, Math.min(maxAllowed, candidate)));
    }

    public double clampHigh(double candidate) {
        double hiBound = getMax();
        double minAllowed = Math.min(hiBound, getLowValue() + getMinGap());
        return snap(Math.max(minAllowed, Math.min(hiBound, candidate)));
    }

    private double snap(double raw) {
        double step = getSnapStep();
        if (step <= 0.0) {
            return raw;
        }
        return getMin() + Math.round((raw - getMin()) / step) * step;
    }

    /**
     * Handles keyboard adjustment for either the low or high thumb cleanly (RTL-aware).
     */
    public boolean handleKey(KeyCode code, boolean adjustHighThumb) {
        if (isDisabled() || code == null) {
            return false;
        }
        double range = getMax() - getMin();
        double step = getSnapStep() > 0 ? getSnapStep() : Math.max(0.5, range / 40.0);
        double page = Math.max(step * 4.0, range / 10.0);
        boolean rtl = getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;

        double cur = adjustHighThumb ? getHighValue() : getLowValue();
        double next;
        switch (code) {
            case HOME:
                next = adjustHighThumb ? getLowValue() + getMinGap() : getMin();
                break;
            case END:
                next = adjustHighThumb ? getMax() : getHighValue() - getMinGap();
                break;
            case LEFT:
                next = cur + (rtl ? step : -step);
                break;
            case RIGHT:
                next = cur + (rtl ? -step : step);
                break;
            case DOWN:
                next = cur - step;
                break;
            case UP:
                next = cur + step;
                break;
            case PAGE_DOWN:
                next = cur - page;
                break;
            case PAGE_UP:
                next = cur + page;
                break;
            default:
                next = Double.NaN;
                break;
        }
        if (Double.isNaN(next)) {
            return false;
        }
        if (adjustHighThumb) {
            setHighValue(next);
        } else {
            setLowValue(next);
        }
        return true;
    }

    public String formatReadout(double val) {
        String num = Math.abs(val - Math.rint(val)) < 0.05
                ? Long.toString(Math.round(val))
                : String.format(Locale.ROOT, "%.1f", val);
        return num + getUnitSuffix();
    }

    private static final class RangeSliderSkin extends SkinBase<RangeSlider> {

        private static final double THUMB_SIZE = 16.0;
        private static final double TRACK_THICKNESS = 6.0;

        private final Region track = new Region();
        private final Region fill = new Region();
        private final StackPane lowThumb = new StackPane();
        private final StackPane highThumb = new StackPane();
        private final Label lowBubbleLbl = new Label();
        private final StackPane lowBubble = new StackPane(lowBubbleLbl);
        private final Label highBubbleLbl = new Label();
        private final StackPane highBubble = new StackPane(highBubbleLbl);

        private int activeDragThumb = 0; // 0=none, 1=low, 2=high
        private boolean selectedHighForKeys = false;
        private boolean bubblesVisible = false;
        private double trackStart = 0.0;
        private double trackLength = 100.0;
        private double lastX = 0.0;
        private double lastY = 0.0;
        private double lastW = 0.0;
        private double lastH = 0.0;
        private boolean hasBounds = false;
        private String lastLowText = "";
        private String lastHighText = "";

        private final ChangeListener<Object> layoutListener;
        private final ChangeListener<Number> valueListener;

        RangeSliderSkin(RangeSlider control) {
            super(control);
            track.getStyleClass().add("ms-track");
            track.setManaged(false);
            fill.getStyleClass().add("ms-fill");
            fill.setManaged(false);

            lowThumb.getStyleClass().add("ms-thumb");
            lowThumb.setManaged(false);
            highThumb.getStyleClass().add("ms-thumb");
            highThumb.setManaged(false);
            lowThumb.setPrefSize(THUMB_SIZE, THUMB_SIZE);
            highThumb.setPrefSize(THUMB_SIZE, THUMB_SIZE);

            lowBubbleLbl.getStyleClass().addAll("ms-bubble-label", "type-12");
            highBubbleLbl.getStyleClass().addAll("ms-bubble-label", "type-12");
            lowBubble.getStyleClass().add("ms-bubble");
            highBubble.getStyleClass().add("ms-bubble");
            lowBubble.setManaged(false);
            highBubble.setManaged(false);
            lowBubble.setMouseTransparent(true);
            highBubble.setMouseTransparent(true);
            lowBubble.setOpacity(0.0);
            highBubble.setOpacity(0.0);

            getChildren().addAll(track, fill, lowThumb, highThumb, lowBubble, highBubble);

            layoutListener = (o, ov, nv) -> {
                updateBubbleLabels();
                getSkinnable().requestLayout();
            };
            valueListener = (o, ov, nv) -> {
                updateBubbleLabels();
                repositionDynamicParts();
            };
            control.minProperty().addListener(layoutListener);
            control.maxProperty().addListener(layoutListener);
            control.lowValueProperty().addListener(valueListener);
            control.highValueProperty().addListener(valueListener);
            control.unitSuffixProperty().addListener(layoutListener);
            control.nodeOrientationProperty().addListener(layoutListener);

            control.addEventHandler(MouseEvent.MOUSE_PRESSED, this::onPressed);
            control.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::onDragged);
            control.addEventHandler(MouseEvent.MOUSE_RELEASED, this::onReleased);
            control.addEventHandler(KeyEvent.KEY_PRESSED, this::onKeyPressed);

            lowThumb.setOnMouseEntered(e -> emphasize(lowThumb, true));
            lowThumb.setOnMouseExited(e -> emphasize(lowThumb, activeDragThumb == 1));
            highThumb.setOnMouseEntered(e -> emphasize(highThumb, true));
            highThumb.setOnMouseExited(e -> emphasize(highThumb, activeDragThumb == 2));

            updateBubbleLabels();
        }

        private void onPressed(MouseEvent e) {
            RangeSlider rs = getSkinnable();
            if (rs == null || rs.isDisabled()) {
                return;
            }
            rs.requestFocus();
            double distLow = Math.abs(e.getX() - (lowThumb.getLayoutX() + THUMB_SIZE * 0.5));
            double distHigh = Math.abs(e.getX() - (highThumb.getLayoutX() + THUMB_SIZE * 0.5));
            activeDragThumb = (distHigh < distLow) ? 2 : 1;
            selectedHighForKeys = (activeDragThumb == 2);

            emphasize(activeDragThumb == 1 ? lowThumb : highThumb, true);
            showBubbles(true);
            applyMouseX(e.getX());
            e.consume();
        }

        private void onDragged(MouseEvent e) {
            RangeSlider rs = getSkinnable();
            if (rs == null || rs.isDisabled() || activeDragThumb == 0) {
                return;
            }
            applyMouseX(e.getX());
            e.consume();
        }

        private void onReleased(MouseEvent e) {
            if (activeDragThumb == 0) {
                return;
            }
            activeDragThumb = 0;
            emphasize(lowThumb, false);
            emphasize(highThumb, false);
            showBubbles(false);
            e.consume();
        }

        private void onKeyPressed(KeyEvent e) {
            RangeSlider rs = getSkinnable();
            if (rs == null) {
                return;
            }
            if (e.getCode() == KeyCode.TAB && !e.isShiftDown() && !selectedHighForKeys) {
                selectedHighForKeys = true;
                emphasize(lowThumb, false);
                emphasize(highThumb, true);
                e.consume();
                return;
            }
            if (rs.handleKey(e.getCode(), selectedHighForKeys)) {
                e.consume();
            }
        }

        private void applyMouseX(double mouseX) {
            RangeSlider rs = getSkinnable();
            boolean rtl = rs.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            double ratio = ModernSlider.computeRatioForCoordinate(
                    mouseX, trackStart, trackLength, Orientation.HORIZONTAL, rtl);
            double value = rs.getMin() + ratio * (rs.getMax() - rs.getMin());
            if (activeDragThumb == 1) {
                rs.setLowValue(value);
            } else if (activeDragThumb == 2) {
                rs.setHighValue(value);
            }
        }

        private void emphasize(StackPane thumbNode, boolean up) {
            double s = up ? 1.18 : 1.0;
            if (Motion.isReduceMotion()) {
                thumbNode.setScaleX(s);
                thumbNode.setScaleY(s);
                return;
            }
            ScaleTransition st = new ScaleTransition(Motion.FAST, thumbNode);
            st.setToX(s);
            st.setToY(s);
            st.setInterpolator(Motion.DECELERATE);
            st.play();
        }

        private void showBubbles(boolean show) {
            bubblesVisible = show;
            if (show) {
                repositionDynamicParts();
            }
            if (Motion.isReduceMotion()) {
                lowBubble.setOpacity(show ? 1.0 : 0.0);
                highBubble.setOpacity(show ? 1.0 : 0.0);
                return;
            }
            fadeBubble(lowBubble, show);
            fadeBubble(highBubble, show);
        }

        private static void fadeBubble(StackPane bubble, boolean show) {
            FadeTransition ft = new FadeTransition(Motion.FAST, bubble);
            ft.setToValue(show ? 1.0 : 0.0);
            ft.play();
        }

        private void updateBubbleLabels() {
            RangeSlider rs = getSkinnable();
            if (rs == null) {
                return;
            }
            String lowTxt = rs.formatReadout(rs.getLowValue());
            if (!lowTxt.equals(lastLowText)) {
                lastLowText = lowTxt;
                lowBubbleLbl.setText(lowTxt);
            }
            String highTxt = rs.formatReadout(rs.getHighValue());
            if (!highTxt.equals(lastHighText)) {
                lastHighText = highTxt;
                highBubbleLbl.setText(highTxt);
            }
        }

        @Override
        protected void layoutChildren(double x, double y, double w, double h) {
            this.lastX = x;
            this.lastY = y;
            this.lastW = w;
            this.lastH = h;
            this.hasBounds = w > 0.0 && h > 0.0;
            trackStart = x + THUMB_SIZE * 0.5;
            trackLength = Math.max(30.0, w - THUMB_SIZE);
            double cy = snapPositionY(y + h * 0.5);
            track.resizeRelocate(trackStart, cy - TRACK_THICKNESS * 0.5, trackLength, TRACK_THICKNESS);
            repositionDynamicParts();
        }

        private void repositionDynamicParts() {
            RangeSlider rs = getSkinnable();
            if (!hasBounds || rs == null) {
                return;
            }
            double x = lastX;
            double y = lastY;
            double w = lastW;
            double h = lastH;
            boolean rtl = rs.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            double cy = snapPositionY(y + h * 0.5);

            double span = Math.max(1e-6, rs.getMax() - rs.getMin());
            double lowRatio = Math.max(0.0, Math.min(1.0, (rs.getLowValue() - rs.getMin()) / span));
            double highRatio = Math.max(0.0, Math.min(1.0, (rs.getHighValue() - rs.getMin()) / span));

            double lowX = trackStart + (rtl ? (1.0 - lowRatio) : lowRatio) * trackLength;
            double highX = trackStart + (rtl ? (1.0 - highRatio) : highRatio) * trackLength;

            double fillLeft = Math.min(lowX, highX);
            double fillWidth = Math.abs(highX - lowX);
            fill.resizeRelocate(fillLeft, cy - TRACK_THICKNESS * 0.5, fillWidth, TRACK_THICKNESS);

            double thumbTop = snapPositionY(cy - THUMB_SIZE * 0.5);
            lowThumb.resizeRelocate(snapPositionX(lowX - THUMB_SIZE * 0.5), thumbTop, THUMB_SIZE, THUMB_SIZE);
            highThumb.resizeRelocate(snapPositionX(highX - THUMB_SIZE * 0.5), thumbTop, THUMB_SIZE, THUMB_SIZE);

            if (bubblesVisible || lowBubble.getOpacity() > 0.005 || highBubble.getOpacity() > 0.005) {
                double lbw = Math.max(36.0, lowBubbleLbl.prefWidth(-1) + 12.0);
                double hbw = Math.max(36.0, highBubbleLbl.prefWidth(-1) + 12.0);
                lowBubble.resizeRelocate(Math.max(0, lowX - lbw * 0.5), thumbTop - 28.0, lbw, 22.0);
                highBubble.resizeRelocate(Math.min(x + w - hbw, highX - hbw * 0.5), thumbTop - 28.0, hbw, 22.0);
            }
        }

        @Override
        protected double computePrefWidth(double height, double topInset, double rightInset, double bottomInset, double leftInset) {
            return leftInset + rightInset + 220.0;
        }

        @Override
        protected double computePrefHeight(double width, double topInset, double rightInset, double bottomInset, double leftInset) {
            return topInset + bottomInset + 28.0;
        }

        @Override
        public void dispose() {
            RangeSlider rs = getSkinnable();
            if (rs != null) {
                rs.minProperty().removeListener(layoutListener);
                rs.maxProperty().removeListener(layoutListener);
                rs.lowValueProperty().removeListener(valueListener);
                rs.highValueProperty().removeListener(valueListener);
                rs.unitSuffixProperty().removeListener(layoutListener);
                rs.nodeOrientationProperty().removeListener(layoutListener);
            }
            getChildren().clear();
            super.dispose();
        }
    }
}
