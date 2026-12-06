package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.util.Duration;

import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * Central motion system for DayPulse: semantic duration tokens, named cubic-bezier splines,
 * a critically damped {@link SpringValue} integrator, reusable GPU-only animation primitives
 * (translate / scale / opacity only), and global Reduce Motion enforcement.
 */
public final class Motion {

    /** 90 ms instant settle (also fallback duration under Reduce Motion). */
    public static final Duration INSTANT = Duration.millis(90);
    /** 150 ms quick micro-interactions (hover, press, close, icon pulse). */
    public static final Duration FAST = Duration.millis(150);
    /** 250 ms standard component transitions (cards, tabs, workspace swap). */
    public static final Duration BASE = Duration.millis(250);
    /** 500 ms ambient/chart/drawer transitions. */
    public static final Duration SLOW = Duration.millis(500);
    /** 1500 ms ambient theme veil crossfade. */
    public static final Duration THEME_CROSSFADE = Duration.millis(1500);

    public static final Duration STAGGER_STEP = Duration.millis(30);
    public static final int MAX_STAGGER_ITEMS = 10;

    /** Standard Material 3 / fluent easing. */
    public static final Interpolator STANDARD = Interpolator.SPLINE(0.20, 0.00, 0.00, 1.00);
    /** Decelerate curve for smooth entrances (fast start, soft landing). */
    public static final Interpolator DECELERATE = Interpolator.SPLINE(0.05, 0.70, 0.10, 1.00);
    /** Accelerate curve for crisp exits. */
    public static final Interpolator ACCELERATE = Interpolator.SPLINE(0.30, 0.00, 0.80, 0.15);
    /** Emphasized curve for spatial workspace / dock indicator shifts. */
    public static final Interpolator EMPHASIZED = Interpolator.SPLINE(0.22, 0.68, 0.00, 1.00);

    private static volatile boolean globalReduceMotion = false;

    private Motion() {
    }

    public static boolean isReduceMotion() {
        return globalReduceMotion;
    }

    public static void setReduceMotion(boolean reduceMotion) {
        globalReduceMotion = reduceMotion;
    }

    public static Duration effectiveDuration(Duration requested) {
        return globalReduceMotion ? INSTANT : requested;
    }

    public static FadeTransition fadeIn(Node node) {
        return fadeIn(node, BASE, null);
    }

    public static FadeTransition fadeIn(Node node, Duration duration, Runnable onFinished) {
        Duration effective = effectiveDuration(duration);
        enableSpeedCache(node);
        node.setOpacity(0.0);
        FadeTransition ft = new FadeTransition(effective, node);
        ft.setFromValue(0.0);
        ft.setToValue(1.0);
        ft.setInterpolator(DECELERATE);
        ft.setOnFinished(e -> {
            clearSpeedCache(node);
            if (onFinished != null) {
                onFinished.run();
            }
        });
        ft.play();
        return ft;
    }

    public static FadeTransition fadeOut(Node node, Duration duration, Runnable onFinished) {
        Duration effective = effectiveDuration(duration);
        enableSpeedCache(node);
        FadeTransition ft = new FadeTransition(effective, node);
        ft.setFromValue(node.getOpacity());
        ft.setToValue(0.0);
        ft.setInterpolator(ACCELERATE);
        ft.setOnFinished(e -> {
            clearSpeedCache(node);
            if (onFinished != null) {
                onFinished.run();
            }
        });
        ft.play();
        return ft;
    }

    public static ParallelTransition slideIn(Node node, double offsetX, double offsetY, Duration duration) {
        Duration effective = effectiveDuration(duration);
        enableSpeedCache(node);
        node.setOpacity(0.0);

        FadeTransition fade = new FadeTransition(effective, node);
        fade.setFromValue(0.0);
        fade.setToValue(1.0);
        fade.setInterpolator(DECELERATE);

        ParallelTransition group = new ParallelTransition(fade);
        if (!globalReduceMotion && (Math.abs(offsetX) > 0.1 || Math.abs(offsetY) > 0.1)) {
            node.setTranslateX(offsetX);
            node.setTranslateY(offsetY);
            TranslateTransition slide = new TranslateTransition(effective, node);
            slide.setFromX(offsetX);
            slide.setFromY(offsetY);
            slide.setToX(0.0);
            slide.setToY(0.0);
            slide.setInterpolator(DECELERATE);
            group.getChildren().add(slide);
        } else {
            node.setTranslateX(0.0);
            node.setTranslateY(0.0);
        }
        group.setOnFinished(e -> {
            node.setOpacity(1.0);
            node.setTranslateX(0.0);
            node.setTranslateY(0.0);
            clearSpeedCache(node);
        });
        group.play();
        return group;
    }

    public static ParallelTransition pop(Node node) {
        if (globalReduceMotion) {
            node.setScaleX(1.0);
            node.setScaleY(1.0);
            return new ParallelTransition(fadeIn(node, INSTANT, null));
        }
        node.setOpacity(0.0);
        node.setScaleX(0.94);
        node.setScaleY(0.94);

        FadeTransition fade = new FadeTransition(FAST, node);
        fade.setFromValue(0.0);
        fade.setToValue(1.0);
        fade.setInterpolator(DECELERATE);

        ScaleTransition scale = new ScaleTransition(BASE, node);
        scale.setFromX(0.94);
        scale.setFromY(0.94);
        scale.setToX(1.0);
        scale.setToY(1.0);
        scale.setInterpolator(DECELERATE);

        ParallelTransition group = new ParallelTransition(fade, scale);
        group.setOnFinished(e -> {
            node.setOpacity(1.0);
            node.setScaleX(1.0);
            node.setScaleY(1.0);
        });
        group.play();
        return group;
    }

    public static Timeline shake(Node node) {
        if (globalReduceMotion) {
            node.setTranslateX(0.0);
            return new Timeline();
        }
        enableSpeedCache(node);
        Timeline tl = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(node.translateXProperty(), 0.0)),
                new KeyFrame(Duration.millis(55), new KeyValue(node.translateXProperty(), -7.0, STANDARD)),
                new KeyFrame(Duration.millis(115), new KeyValue(node.translateXProperty(), 6.0, STANDARD)),
                new KeyFrame(Duration.millis(175), new KeyValue(node.translateXProperty(), -4.0, STANDARD)),
                new KeyFrame(Duration.millis(235), new KeyValue(node.translateXProperty(), 2.0, STANDARD)),
                new KeyFrame(Duration.millis(290), new KeyValue(node.translateXProperty(), 0.0, STANDARD))
        );
        tl.setOnFinished(e -> {
            node.setTranslateX(0.0);
            clearSpeedCache(node);
        });
        tl.play();
        return tl;
    }

    /**
     * Staggers up to {@value #MAX_STAGGER_ITEMS} items by {@code 30 ms} each; items beyond the cap appear immediately.
     */
    public static void stagger(List<? extends Node> nodes) {
        stagger(nodes, 0.0, 12.0, BASE);
    }

    public static void stagger(List<? extends Node> nodes, double offsetX, double offsetY, Duration itemDuration) {
        if (nodes == null || nodes.isEmpty()) {
            return;
        }
        if (globalReduceMotion) {
            for (Node n : nodes) {
                n.setOpacity(1.0);
                n.setTranslateX(0.0);
                n.setTranslateY(0.0);
            }
            return;
        }
        int animatedLimit = Math.min(nodes.size(), MAX_STAGGER_ITEMS);
        for (int i = 0; i < animatedLimit; i++) {
            Node node = nodes.get(i);
            enableSpeedCache(node);
            node.setOpacity(0.0);
            node.setTranslateX(offsetX);
            node.setTranslateY(offsetY);

            Duration delay = STAGGER_STEP.multiply(i);
            FadeTransition fade = new FadeTransition(itemDuration, node);
            fade.setFromValue(0.0);
            fade.setToValue(1.0);
            fade.setInterpolator(DECELERATE);

            TranslateTransition slide = new TranslateTransition(itemDuration, node);
            slide.setFromX(offsetX);
            slide.setFromY(offsetY);
            slide.setToX(0.0);
            slide.setToY(0.0);
            slide.setInterpolator(DECELERATE);

            ParallelTransition pt = new ParallelTransition(fade, slide);
            pt.setDelay(delay);
            pt.setOnFinished(e -> {
                node.setOpacity(1.0);
                node.setTranslateX(0.0);
                node.setTranslateY(0.0);
                clearSpeedCache(node);
            });
            pt.play();
        }
        for (int i = animatedLimit; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            n.setOpacity(1.0);
            n.setTranslateX(0.0);
            n.setTranslateY(0.0);
        }
    }

    /**
     * Smoothly interpolates a numeric readout using {@link #DECELERATE}, snapping immediately under Reduce Motion.
     */
    public static javafx.animation.Animation countUp(
            double fromValue,
            double toValue,
            Duration duration,
            DoubleConsumer consumer) {
        if (globalReduceMotion || Math.abs(toValue - fromValue) < 1e-6) {
            consumer.accept(toValue);
            return new Timeline();
        }
        javafx.animation.Transition t = new javafx.animation.Transition() {
            {
                setCycleDuration(duration);
                setInterpolator(DECELERATE);
            }

            @Override
            protected void interpolate(double frac) {
                consumer.accept(fromValue + (toValue - fromValue) * frac);
            }
        };
        t.play();
        return t;
    }

    public static void enableSpeedCache(Node node) {
        if (node != null) {
            node.setCache(true);
            node.setCacheHint(CacheHint.SPEED);
        }
    }

    public static void clearSpeedCache(Node node) {
        if (node != null) {
            node.setCache(false);
            node.setCacheHint(CacheHint.DEFAULT);
        }
    }

    /**
     * Critically damped spring solver (\(\zeta = 1.0\)) for responsive zero-overshoot motion
     * across thumbs, dock indicators, drag settle, and dials.
     */
    public static final class SpringValue {

        private double value;
        private double velocity;
        private double target;
        private final double omega;

        public SpringValue(double initialValue, double naturalFrequencyRadPerSec) {
            this.value = initialValue;
            this.target = initialValue;
            this.velocity = 0.0;
            this.omega = Math.max(1.0, naturalFrequencyRadPerSec);
        }

        public void setTarget(double target) {
            this.target = target;
        }

        public void snapTo(double v) {
            this.value = v;
            this.target = v;
            this.velocity = 0.0;
        }

        public double getValue() {
            return value;
        }

        public double getTarget() {
            return target;
        }

        public double getVelocity() {
            return velocity;
        }

        /**
         * Exact closed-form step for a critically damped spring over clamped {@code dtSeconds}
         * so large frame gaps never overshoot or go unstable.
         */
        public boolean step(double dtSeconds) {
            double dt = Math.min(FrameClock.MAX_DT_SECONDS, Math.max(0.0, dtSeconds));
            if (isSettled()) {
                snapTo(target);
                return false;
            }
            double x0 = value - target;
            double v0 = velocity;
            double exp = Math.exp(-omega * dt);
            double c1 = x0;
            double c2 = v0 + omega * x0;

            value = target + (c1 + c2 * dt) * exp;
            velocity = (v0 - omega * c2 * dt) * exp;

            if (isSettled()) {
                snapTo(target);
                return false;
            }
            return true;
        }

        public boolean isSettled() {
            return Math.abs(target - value) < 1e-3 && Math.abs(velocity) < 1e-2;
        }
    }
}
