package com.daypulse.ui;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Orientation;
import javafx.scene.control.Skin;
import javafx.scene.control.Slider;
import javafx.scene.input.KeyCode;

import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * Enhanced {@link Slider} subclass with a custom {@link ModernSliderSkin}: thin rounded track,
 * module accent fill gradient, hover/drag-scaling thumb with soft glow, live floating value bubble,
 * smooth spring programmatic transitions, optional snap ticks &amp; labels, full keyboard &amp; RTL support,
 * and a vertical EQ variant with dB labels and center zero line.
 */
public class ModernSlider extends Slider {

    public enum AccentTone {
        PRIMARY("slider-accent-primary"),
        AMBER("slider-accent-amber"),
        BLUE("slider-accent-blue"),
        MINT("slider-accent-mint"),
        CORAL("slider-accent-coral"),
        VIOLET("slider-accent-violet"),
        ROSE("slider-accent-rose");

        private final String styleClass;

        AccentTone(String styleClass) {
            this.styleClass = styleClass;
        }

        public String styleClass() {
            return styleClass;
        }
    }

    private final ObjectProperty<AccentTone> accentTone = new SimpleObjectProperty<>(AccentTone.AMBER);
    private final BooleanProperty showValueBubble = new SimpleBooleanProperty(true);
    private final BooleanProperty eqCenterZero = new SimpleBooleanProperty(false);
    private final StringProperty valueSuffix = new SimpleStringProperty("");
    private final ObjectProperty<DoubleFunction<String>> valueFormatter = new SimpleObjectProperty<>(null);

    public ModernSlider() {
        this(0.0, 100.0, 50.0);
    }

    public ModernSlider(double min, double max, double value) {
        super(min, max, value);
        getStyleClass().addAll("modern-slider", AccentTone.AMBER.styleClass());
        setFocusTraversable(true);

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new ModernSliderSkin(this);
    }

    public AccentTone getAccentTone() {
        return accentTone.get();
    }

    public void setAccentTone(AccentTone tone) {
        accentTone.set(tone != null ? tone : AccentTone.AMBER);
    }

    public ObjectProperty<AccentTone> accentToneProperty() {
        return accentTone;
    }

    public boolean isShowValueBubble() {
        return showValueBubble.get();
    }

    public void setShowValueBubble(boolean show) {
        showValueBubble.set(show);
    }

    public BooleanProperty showValueBubbleProperty() {
        return showValueBubble;
    }

    /** Enables center zero-line & dB scale styling for vertical equalizer bands. */
    public boolean isEqCenterZero() {
        return eqCenterZero.get();
    }

    public void setEqCenterZero(boolean enabled) {
        eqCenterZero.set(enabled);
    }

    public BooleanProperty eqCenterZeroProperty() {
        return eqCenterZero;
    }

    public String getValueSuffix() {
        return valueSuffix.get();
    }

    public void setValueSuffix(String suffix) {
        valueSuffix.set(suffix != null ? suffix : "");
    }

    public StringProperty valueSuffixProperty() {
        return valueSuffix;
    }

    public DoubleFunction<String> getValueFormatter() {
        return valueFormatter.get();
    }

    public void setValueFormatter(DoubleFunction<String> formatter) {
        valueFormatter.set(formatter);
    }

    public ObjectProperty<DoubleFunction<String>> valueFormatterProperty() {
        return valueFormatter;
    }

    public String formatValueText(double val) {
        DoubleFunction<String> fmt = getValueFormatter();
        if (fmt != null) {
            return fmt.apply(val);
        }
        String num;
        if (Math.abs(val - Math.rint(val)) < 0.05 && Math.abs(getMax() - getMin()) >= 5.0) {
            num = Long.toString(Math.round(val));
        } else {
            num = String.format(Locale.ROOT, "%.1f", val);
        }
        return num + getValueSuffix();
    }

    /**
     * Animates the thumb/fill visually to {@code targetValue} while updating the bound model value.
     */
    public void animateTo(double targetValue) {
        double clamped = snapAndClamp(
                targetValue, getMin(), getMax(), isSnapToTicks(), getMajorTickUnit(), getMinorTickCount());
        if (getSkin() instanceof ModernSliderSkin && !Motion.isReduceMotion()) {
            ModernSliderSkin skin = (ModernSliderSkin) getSkin();
            skin.beginProgrammaticTween();
        }
        setValue(clamped);
    }

    /**
     * Pure clamping & optional tick snapping shared cleanly between UI interactions and tests.
     */
    public static double snapAndClamp(
            double raw,
            double min,
            double max,
            boolean snapToTicks,
            double majorTickUnit,
            int minorTickCount) {
        if (max <= min) {
            return min;
        }
        double clamped = Math.max(min, Math.min(max, raw));
        if (!snapToTicks || majorTickUnit <= 0.0) {
            return clamped;
        }
        double divisor = Math.max(1, minorTickCount + 1);
        double step = majorTickUnit / divisor;
        if (step <= 0.0) {
            return clamped;
        }
        double snapped = min + Math.round((clamped - min) / step) * step;
        return Math.max(min, Math.min(max, snapped));
    }

    /**
     * Applies keyboard navigation keys ({@code LEFT/RIGHT/UP/DOWN/HOME/END/PAGE_UP/PAGE_DOWN}),
     * flipping left/right in horizontal RTL orientation. Returns {@code true} if handled.
     */
    public boolean handleKey(KeyCode code) {
        if (isDisabled() || code == null) {
            return false;
        }
        double min = getMin();
        double max = getMax();
        if (max <= min) {
            return false;
        }
        double range = max - min;
        double smallStep = isSnapToTicks() && getMajorTickUnit() > 0
                ? getMajorTickUnit() / Math.max(1, getMinorTickCount() + 1)
                : (getBlockIncrement() > 0 ? Math.min(getBlockIncrement(), range / 20.0) : range / 50.0);
        if (smallStep <= 0.0) {
            smallStep = range / 50.0;
        }
        double pageStep = Math.max(smallStep * 4.0, range / 10.0);
        boolean rtlHorizontal = getOrientation() == Orientation.HORIZONTAL
                && getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;

        double next;
        switch (code) {
            case HOME:
                next = min;
                break;
            case END:
                next = max;
                break;
            case LEFT:
                next = getValue() + (rtlHorizontal ? smallStep : -smallStep);
                break;
            case RIGHT:
                next = getValue() + (rtlHorizontal ? -smallStep : smallStep);
                break;
            case DOWN:
                next = getValue() - smallStep;
                break;
            case UP:
                next = getValue() + smallStep;
                break;
            case PAGE_DOWN:
                next = getValue() - pageStep;
                break;
            case PAGE_UP:
                next = getValue() + pageStep;
                break;
            default:
                next = Double.NaN;
                break;
        }
        if (Double.isNaN(next)) {
            return false;
        }
        animateTo(next);
        return true;
    }

    public static double computeRatioForCoordinate(
            double localPos,
            double trackStart,
            double trackLength,
            Orientation orientation,
            boolean rtlHorizontal) {
        if (trackLength <= 1.0) {
            return 0.0;
        }
        double raw = (localPos - trackStart) / trackLength;
        double clamped = Math.max(0.0, Math.min(1.0, raw));
        if (orientation == Orientation.VERTICAL) {
            return 1.0 - clamped;
        }
        return rtlHorizontal ? (1.0 - clamped) : clamped;
    }
}
