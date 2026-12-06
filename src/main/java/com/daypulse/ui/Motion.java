package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.geometry.Bounds;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.Pane;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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
    /** Global cap enforcing at most 2 simultaneous heavy transitions on screen. */
    public static final int MAX_HEAVY_ANIMATIONS = 2;

    /** Release token returned by {@link #tryAcquireHeavy()}. */
    @FunctionalInterface
    public interface HeavyHandle {
        void finish();
    }

    private static final AtomicInteger activeHeavyAnimations = new AtomicInteger(0);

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

    public static int getActiveHeavyCount() {
        return activeHeavyAnimations.get();
    }

    public static boolean canStartHeavy() {
        return !globalReduceMotion && activeHeavyAnimations.get() < MAX_HEAVY_ANIMATIONS;
    }

    /**
     * Attempts to reserve one of the {@value #MAX_HEAVY_ANIMATIONS} concurrent heavy-animation slots.
     * Returns an idempotent handle that releases the slot on completion, or {@code null} when Reduce Motion
     * is active or the concurrency cap is already reached.
     */
    public static HeavyHandle tryAcquireHeavy() {
        if (globalReduceMotion) {
            return null;
        }
        while (true) {
            int cur = activeHeavyAnimations.get();
            if (cur >= MAX_HEAVY_ANIMATIONS) {
                return null;
            }
            if (activeHeavyAnimations.compareAndSet(cur, cur + 1)) {
                AtomicBoolean released = new AtomicBoolean(false);
                return () -> {
                    if (released.compareAndSet(false, true)) {
                        activeHeavyAnimations.decrementAndGet();
                    }
                };
            }
        }
    }

    public static void resetHeavyBudget() {
        activeHeavyAnimations.set(0);
    }

    /**
     * Checks whether both source and target nodes share a live scene with non-zero bounds
     * suitable for a shared-element transition.
     */
    public static boolean canResolveSharedBounds(Pane overlayLayer, Node sourceNode, Node targetNode) {
        if (overlayLayer == null || sourceNode == null || targetNode == null) {
            return false;
        }
        if (overlayLayer.getScene() == null
                || sourceNode.getScene() != overlayLayer.getScene()
                || targetNode.getScene() != overlayLayer.getScene()) {
            return false;
        }
        Bounds src = sourceNode.localToScene(sourceNode.getBoundsInLocal());
        Bounds dst = targetNode.localToScene(targetNode.getBoundsInLocal());
        return src != null && dst != null && src.getWidth() > 2.0 && src.getHeight() > 2.0
                && dst.getWidth() > 2.0 && dst.getHeight() > 2.0;
    }

    /**
     * Shared-element GPU transition flying a cloned preview from {@code sourceNode}'s scene bounds
     * into {@code targetNode}'s final resting box (scale + translate + fade only). Automatically
     * falls back to a crisp crossfade when bounds cannot be resolved, Reduce Motion is active,
     * or the heavy-animation budget is full.
     */
    public static void sharedElementExpand(
            Pane overlayLayer,
            Node sourceNode,
            Node targetNode,
            Node flyingPreview,
            Duration duration,
            Runnable onComplete) {
        if (targetNode == null) {
            if (onComplete != null) {
                onComplete.run();
            }
            return;
        }
        HeavyHandle heavy = null;
        if (globalReduceMotion
                || flyingPreview == null
                || !canResolveSharedBounds(overlayLayer, sourceNode, targetNode)
                || (heavy = tryAcquireHeavy()) == null) {
            targetNode.setOpacity(0.0);
            fadeIn(targetNode, FAST, onComplete);
            return;
        }

        final HeavyHandle handle = heavy;
        Bounds srcLocal = overlayLayer.sceneToLocal(sourceNode.localToScene(sourceNode.getBoundsInLocal()));
        Bounds dstLocal = overlayLayer.sceneToLocal(targetNode.localToScene(targetNode.getBoundsInLocal()));
        if (srcLocal == null || dstLocal == null || dstLocal.getWidth() <= 2.0 || dstLocal.getHeight() <= 2.0) {
            handle.finish();
            fadeIn(targetNode, FAST, onComplete);
            return;
        }

        flyingPreview.setManaged(false);
        flyingPreview.setMouseTransparent(true);
        flyingPreview.resizeRelocate(dstLocal.getMinX(), dstLocal.getMinY(), dstLocal.getWidth(), dstLocal.getHeight());

        double dx = (srcLocal.getMinX() + srcLocal.getWidth() / 2.0) - (dstLocal.getMinX() + dstLocal.getWidth() / 2.0);
        double dy = (srcLocal.getMinY() + srcLocal.getHeight() / 2.0) - (dstLocal.getMinY() + dstLocal.getHeight() / 2.0);
        double sx = Math.max(0.2, srcLocal.getWidth() / dstLocal.getWidth());
        double sy = Math.max(0.2, srcLocal.getHeight() / dstLocal.getHeight());

        flyingPreview.setTranslateX(dx);
        flyingPreview.setTranslateY(dy);
        flyingPreview.setScaleX(sx);
        flyingPreview.setScaleY(sy);
        flyingPreview.setOpacity(0.95);
        flyingPreview.setCache(true);
        flyingPreview.setCacheHint(CacheHint.QUALITY);

        overlayLayer.getChildren().add(flyingPreview);
        targetNode.setOpacity(0.15);

        Duration dur = effectiveDuration(duration == null ? BASE : duration);
        TranslateTransition move = new TranslateTransition(dur, flyingPreview);
        move.setFromX(dx);
        move.setFromY(dy);
        move.setToX(0.0);
        move.setToY(0.0);
        move.setInterpolator(EMPHASIZED);

        ScaleTransition scale = new ScaleTransition(dur, flyingPreview);
        scale.setFromX(sx);
        scale.setFromY(sy);
        scale.setToX(1.0);
        scale.setToY(1.0);
        scale.setInterpolator(EMPHASIZED);

        FadeTransition targetIn = new FadeTransition(dur, targetNode);
        targetIn.setFromValue(0.15);
        targetIn.setToValue(1.0);
        targetIn.setInterpolator(DECELERATE);

        ParallelTransition group = new ParallelTransition(move, scale, targetIn);
        Runnable finishCleanup = () -> {
            handle.finish();
            flyingPreview.setCache(false);
            flyingPreview.setCacheHint(CacheHint.DEFAULT);
            overlayLayer.getChildren().remove(flyingPreview);
            targetNode.setOpacity(1.0);
        };
        group.statusProperty().addListener((o, ov, nv) -> {
            if (nv == javafx.animation.Animation.Status.STOPPED) {
                finishCleanup.run();
            }
        });
        group.setOnFinished(e -> {
            finishCleanup.run();
            if (onComplete != null) {
                onComplete.run();
            }
        });
        group.play();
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
     * Staggers currently rendered non-empty cells of a virtualized {@link ListView} on the very
     * first non-empty load for {@code listKey}, skipping subsequent sorts, filters, or refreshes.
     */
    public static void staggerListViewOnFirstLoad(
            ListView<?> listView,
            Set<String> revealedKeys,
            String listKey) {
        if (listView == null || revealedKeys == null || listKey == null
                || listView.getItems() == null || listView.getItems().isEmpty()) {
            return;
        }
        if (globalReduceMotion || revealedKeys.contains(listKey)) {
            return;
        }
        revealedKeys.add(listKey);
        javafx.application.Platform.runLater(() -> {
            List<Node> cells = new ArrayList<>();
            for (Node node : listView.lookupAll(".list-cell")) {
                if (node instanceof ListCell<?> cell && !cell.isEmpty() && cell.isVisible()) {
                    cells.add(cell);
                    if (cells.size() >= MAX_STAGGER_ITEMS) {
                        break;
                    }
                }
            }
            if (!cells.isEmpty()) {
                stagger(cells, 0.0, 8.0, FAST);
            }
        });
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
