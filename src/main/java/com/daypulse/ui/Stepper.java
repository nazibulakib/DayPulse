package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;

import java.util.function.IntFunction;

/**
 * Compact numeric stepper control ({@code - [value] +}) with clip-masked rolling-number
 * animations via {@link Motion}, configurable bounds/step, RTL-safe keyboard controls,
 * and Lucide {@link SvgIcons} action buttons.
 */
public class Stepper extends HBox {

    private final IntegerProperty min = new SimpleIntegerProperty(1);
    private final IntegerProperty max = new SimpleIntegerProperty(24);
    private final IntegerProperty step = new SimpleIntegerProperty(1);
    private final IntegerProperty value = new SimpleIntegerProperty(2);
    private final ObjectProperty<IntFunction<String>> valueFormatter =
            new SimpleObjectProperty<>(String::valueOf);

    private final IconButton minusButton;
    private final IconButton plusButton;
    private final StackPane displayPane = new StackPane();
    private final Label primaryLabel = new Label("2");
    private final Label transitionLabel = new Label();
    private final Rectangle displayClip = new Rectangle();

    private Label activeLabel = primaryLabel;
    private Label inactiveLabel = transitionLabel;
    private ParallelTransition activeRoll;
    private boolean updatingValue;

    public Stepper() {
        this(1, 24, 2, 1);
    }

    public Stepper(int minValue, int maxValue, int initialValue, int stepValue) {
        getStyleClass().add("stepper");
        setAlignment(Pos.CENTER);
        setSpacing(2);
        setFocusTraversable(true);
        setAccessibleRole(AccessibleRole.INCREMENT_BUTTON);
        setAccessibleText("Numeric stepper");

        this.min.set(minValue);
        this.max.set(Math.max(minValue, maxValue));
        this.step.set(Math.max(1, stepValue));

        minusButton = new IconButton(SvgIcons.Icon.MINUS, "Decrease");
        minusButton.getStyleClass().add("stepper-btn");
        minusButton.setFocusTraversable(false);
        minusButton.setOnAction(e -> {
            requestFocus();
            decrement();
        });

        plusButton = new IconButton(SvgIcons.Icon.PLUS, "Increase");
        plusButton.getStyleClass().add("stepper-btn");
        plusButton.setFocusTraversable(false);
        plusButton.setOnAction(e -> {
            requestFocus();
            increment();
        });

        primaryLabel.getStyleClass().addAll("stepper-value", "type-13", "type-semibold", "tabular-nums");
        transitionLabel.getStyleClass().addAll("stepper-value", "type-13", "type-semibold", "tabular-nums");
        transitionLabel.setOpacity(0.0);
        transitionLabel.setVisible(false);

        displayClip.widthProperty().bind(displayPane.widthProperty());
        displayClip.heightProperty().bind(displayPane.heightProperty());
        displayPane.setClip(displayClip);
        displayPane.getStyleClass().add("stepper-display");
        displayPane.setMinWidth(44);
        displayPane.setPrefHeight(28);
        displayPane.getChildren().addAll(transitionLabel, primaryLabel);
        HBox.setHgrow(displayPane, Priority.ALWAYS);

        getChildren().addAll(minusButton, displayPane, plusButton);

        int clamped = clampValue(initialValue, this.min.get(), this.max.get());
        updatingValue = true;
        this.value.set(clamped);
        updatingValue = false;
        activeLabel.setText(formatValue(clamped));
        updateButtonStates();

        this.min.addListener((obs, ov, nv) -> {
            if (nv.intValue() > max.get()) {
                max.set(nv.intValue());
            }
            setValue(clampValue(getValue(), getMin(), getMax()));
            updateButtonStates();
        });
        this.max.addListener((obs, ov, nv) -> {
            if (nv.intValue() < min.get()) {
                min.set(nv.intValue());
            }
            setValue(clampValue(getValue(), getMin(), getMax()));
            updateButtonStates();
        });
        this.value.addListener((obs, ov, nv) -> {
            if (updatingValue) {
                return;
            }
            int next = clampValue(nv.intValue(), getMin(), getMax());
            if (next != nv.intValue()) {
                updatingValue = true;
                this.value.set(next);
                updatingValue = false;
            }
            animateRoll(ov.intValue(), next);
            updateButtonStates();
        });
        this.valueFormatter.addListener((obs, ov, nv) -> activeLabel.setText(formatValue(getValue())));
        disabledProperty().addListener((obs, ov, nv) -> updateButtonStates());

        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (isDisabled()) {
                return;
            }
            boolean rtl = getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            int next = nextValueForKey(getValue(), getMin(), getMax(), getStep(), event.getCode(), rtl);
            if (next != getValue()) {
                setValue(next);
                event.consume();
            }
        });
    }

    /**
     * Pure helper: clamps {@code candidate} cleanly within {@code [minVal, maxVal]}.
     */
    public static int clampValue(int candidate, int minVal, int maxVal) {
        int lo = Math.min(minVal, maxVal);
        int hi = Math.max(minVal, maxVal);
        return Math.max(lo, Math.min(hi, candidate));
    }

    /**
     * Pure helper: resolves the next stepper value for a keyboard navigation key press,
     * reversing horizontal arrow meaning under RTL layouts.
     */
    public static int nextValueForKey(
            int current, int minVal, int maxVal, int stepVal, KeyCode key, boolean rtl) {
        if (key == null) {
            return clampValue(current, minVal, maxVal);
        }
        int stepSize = Math.max(1, stepVal);
        int delta;
        switch (key) {
            case UP:
            case PLUS:
            case ADD:
            case EQUALS:
                delta = stepSize;
                break;
            case DOWN:
            case MINUS:
            case SUBTRACT:
                delta = -stepSize;
                break;
            case RIGHT:
                delta = rtl ? -stepSize : stepSize;
                break;
            case LEFT:
                delta = rtl ? stepSize : -stepSize;
                break;
            case PAGE_UP:
                delta = stepSize * 5;
                break;
            case PAGE_DOWN:
                delta = -(stepSize * 5);
                break;
            case HOME:
                delta = minVal - current;
                break;
            case END:
                delta = maxVal - current;
                break;
            default:
                delta = 0;
                break;
        }
        return clampValue(current + delta, minVal, maxVal);
    }

    public void increment() {
        setValue(clampValue(getValue() + getStep(), getMin(), getMax()));
    }

    public void decrement() {
        setValue(clampValue(getValue() - getStep(), getMin(), getMax()));
    }

    public int getValue() {
        return value.get();
    }

    public void setValue(int v) {
        value.set(clampValue(v, getMin(), getMax()));
    }

    public IntegerProperty valueProperty() {
        return value;
    }

    public int getMin() {
        return min.get();
    }

    public void setMin(int v) {
        min.set(v);
    }

    public IntegerProperty minProperty() {
        return min;
    }

    public int getMax() {
        return max.get();
    }

    public void setMax(int v) {
        max.set(v);
    }

    public IntegerProperty maxProperty() {
        return max;
    }

    public int getStep() {
        return step.get();
    }

    public void setStep(int v) {
        step.set(Math.max(1, v));
    }

    public IntegerProperty stepProperty() {
        return step;
    }

    public IntFunction<String> getValueFormatter() {
        return valueFormatter.get();
    }

    public void setValueFormatter(IntFunction<String> formatter) {
        valueFormatter.set(formatter);
    }

    public ObjectProperty<IntFunction<String>> valueFormatterProperty() {
        return valueFormatter;
    }

    public void setDisplayMinWidth(double width) {
        displayPane.setMinWidth(width);
    }

    private String formatValue(int v) {
        IntFunction<String> fmt = valueFormatter.get();
        return fmt != null ? fmt.apply(v) : String.valueOf(v);
    }

    private void updateButtonStates() {
        boolean disabled = isDisabled();
        minusButton.setDisable(disabled || getValue() <= getMin());
        plusButton.setDisable(disabled || getValue() >= getMax());
    }

    private void animateRoll(int oldValue, int newValue) {
        if (activeRoll != null) {
            activeRoll.stop();
        }
        String text = formatValue(newValue);
        if (Motion.isReduceMotion() || oldValue == newValue) {
            activeLabel.setText(text);
            activeLabel.setTranslateY(0);
            activeLabel.setOpacity(1.0);
            activeLabel.setVisible(true);
            inactiveLabel.setVisible(false);
            inactiveLabel.setOpacity(0.0);
            return;
        }

        double dir = newValue > oldValue ? 1.0 : -1.0;
        Label outgoing = activeLabel;
        Label incoming = inactiveLabel;

        incoming.setText(text);
        incoming.setVisible(true);
        incoming.setOpacity(0.0);
        incoming.setTranslateY(16.0 * dir);

        outgoing.setVisible(true);
        outgoing.setTranslateY(0.0);
        outgoing.setOpacity(1.0);

        Motion.enableSpeedCache(outgoing);
        Motion.enableSpeedCache(incoming);

        TranslateTransition outSlide = new TranslateTransition(Motion.FAST, outgoing);
        outSlide.setFromY(0.0);
        outSlide.setToY(-16.0 * dir);
        outSlide.setInterpolator(Motion.ACCELERATE);

        FadeTransition outFade = new FadeTransition(Motion.FAST, outgoing);
        outFade.setFromValue(1.0);
        outFade.setToValue(0.0);
        outFade.setInterpolator(Motion.ACCELERATE);

        TranslateTransition inSlide = new TranslateTransition(Motion.FAST, incoming);
        inSlide.setFromY(16.0 * dir);
        inSlide.setToY(0.0);
        inSlide.setInterpolator(Motion.EMPHASIZED);

        FadeTransition inFade = new FadeTransition(Motion.FAST, incoming);
        inFade.setFromValue(0.0);
        inFade.setToValue(1.0);
        inFade.setInterpolator(Motion.DECELERATE);

        ParallelTransition group = new ParallelTransition(outSlide, outFade, inSlide, inFade);
        group.setOnFinished(e -> {
            outgoing.setVisible(false);
            outgoing.setOpacity(0.0);
            outgoing.setTranslateY(0.0);
            incoming.setOpacity(1.0);
            incoming.setTranslateY(0.0);
            Motion.clearSpeedCache(outgoing);
            Motion.clearSpeedCache(incoming);
            activeRoll = null;
        });
        activeLabel = incoming;
        inactiveLabel = outgoing;
        activeRoll = group;
        group.play();
    }
}
