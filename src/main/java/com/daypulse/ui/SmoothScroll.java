package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.ScrollEvent;
import javafx.util.Duration;

import java.util.Set;

/**
 * Mouse-wheel inertial scroll smoothing driven cleanly on {@link FrameClock}, plus
 * idle-fading thin overlay scrollbar behavior for {@link ScrollPane} and {@link ListView}.
 * Native trackpad inertia events bypass extra smoothing to preserve OS physics.
 */
public final class SmoothScroll {

    private static final String ANIMATOR_PROPERTY = "dpSmoothScrollAnimator";
    private static final double IDLE_FADE_DELAY_MS = 1200.0;
    private static final double IDLE_OPACITY = 0.08;
    private static final double ACTIVE_OPACITY = 0.92;

    private SmoothScroll() {
    }

    /**
     * Pure helper: maps pixel {@code deltaY} against scrollable overflow into a clamped target
     * {@code vvalue} in {@code [0.0, 1.0]}.
     */
    public static double computeNextVvalue(
            double currentVvalue,
            double deltaY,
            double contentHeight,
            double viewportHeight) {
        double overflow = Math.max(1.0, contentHeight - viewportHeight);
        double step = -deltaY / overflow;
        return Math.max(0.0, Math.min(1.0, currentVvalue + step));
    }

    /**
     * Pure helper: advances {@code current} exponentially toward {@code target} over
     * {@code dtSeconds} using frame-rate-independent damping.
     */
    public static double advanceTowardTarget(double current, double target, double dtSeconds) {
        double dt = Math.max(0.0, Math.min(FrameClock.MAX_DT_SECONDS, dtSeconds));
        double diff = target - current;
        if (Math.abs(diff) < 1e-4) {
            return target;
        }
        double alpha = 1.0 - Math.exp(-16.0 * dt);
        return current + (diff * alpha);
    }

    /**
     * Enables themed thin overlay scrollbars, idle fade-out, and silky wheel inertia on {@code pane}.
     */
    public static void attach(ScrollPane pane) {
        if (pane == null) {
            return;
        }
        if (!pane.getStyleClass().contains("dp-overlay-scroll")) {
            pane.getStyleClass().add("dp-overlay-scroll");
        }
        ScrollPaneAnimator animator = new ScrollPaneAnimator(pane);
        pane.getProperties().put(ANIMATOR_PROPERTY, animator);
        animator.install();
    }

    /**
     * Stops the pane itself from scrolling while still allowing nested scrollable
     * controls to receive their own gestures.
     */
    public static void blockOuterScroll(ScrollPane pane, boolean blocked) {
        if (pane != null && pane.getProperties().get(ANIMATOR_PROPERTY) instanceof ScrollPaneAnimator animator) {
            animator.setOuterScrollBlocked(blocked);
        }
    }

    /**
     * Enables themed thin overlay scrollbars and idle fade-out on {@code listView}.
     */
    public static void attachListView(ListView<?> listView) {
        if (listView == null) {
            return;
        }
        if (!listView.getStyleClass().contains("dp-overlay-scroll")) {
            listView.getStyleClass().add("dp-overlay-scroll");
        }
        Runnable hookBars = () -> installIdleFadeOnControlBars(listView);
        listView.skinProperty().addListener((obs, ov, nv) -> Platform.runLater(hookBars));
        listView.sceneProperty().addListener((obs, ov, nv) -> {
            if (nv != null) {
                Platform.runLater(hookBars);
            }
        });
        listView.addEventFilter(ScrollEvent.SCROLL, e -> awakenBars(listView));
        Platform.runLater(hookBars);
    }

    private static void installIdleFadeOnControlBars(Control control) {
        Set<Node> nodes = control.lookupAll(".scroll-bar");
        for (Node node : nodes) {
            if (node instanceof ScrollBar) {
                ScrollBar bar = (ScrollBar) node;
                if (bar.getProperties().get("dpIdleFadeInstalled") == null) {
                    bar.getProperties().put("dpIdleFadeInstalled", Boolean.TRUE);
                    PauseTransition idleTimer = new PauseTransition(Duration.millis(IDLE_FADE_DELAY_MS));
                    idleTimer.setOnFinished(e -> fadeBar(bar, IDLE_OPACITY));
                    bar.getProperties().put("dpIdleTimer", idleTimer);
                    bar.setOpacity(IDLE_OPACITY);

                    bar.valueProperty().addListener((o, a, b) -> pulseBar(bar, idleTimer));
                    bar.hoverProperty().addListener((o, a, hovering) -> {
                        if (hovering) {
                            idleTimer.stop();
                            fadeBar(bar, ACTIVE_OPACITY);
                        } else {
                            idleTimer.playFromStart();
                        }
                    });
                }
            }
        }
    }

    private static void awakenBars(Control control) {
        for (Node node : control.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar) {
                ScrollBar bar = (ScrollBar) node;
                Object timerObj = bar.getProperties().get("dpIdleTimer");
                if (timerObj instanceof PauseTransition) {
                    PauseTransition timer = (PauseTransition) timerObj;
                    pulseBar(bar, timer);
                }
            }
        }
    }

    private static void pulseBar(ScrollBar bar, PauseTransition timer) {
        if (bar.getOrientation() != Orientation.VERTICAL && !bar.isVisible()) {
            return;
        }
        fadeBar(bar, ACTIVE_OPACITY);
        timer.playFromStart();
    }

    private static void fadeBar(ScrollBar bar, double targetOpacity) {
        if (Math.abs(bar.getOpacity() - targetOpacity) < 0.02) {
            return;
        }
        if (Motion.isReduceMotion()) {
            bar.setOpacity(targetOpacity);
            return;
        }
        Object prev = bar.getProperties().get("dpBarFade");
        if (prev instanceof FadeTransition) {
            FadeTransition ft = (FadeTransition) prev;
            ft.stop();
        }
        FadeTransition ft = new FadeTransition(Motion.FAST, bar);
        ft.setToValue(targetOpacity);
        ft.setInterpolator(Motion.STANDARD);
        bar.getProperties().put("dpBarFade", ft);
        ft.play();
    }

    private static final class ScrollPaneAnimator {

        private final ScrollPane pane;
        private final FrameClock.FrameListener frameListener = this::onFrame;
        private boolean animating;
        private boolean outerScrollBlocked;
        private double targetVvalue;

        ScrollPaneAnimator(ScrollPane pane) {
            this.pane = pane;
            this.targetVvalue = pane.getVvalue();
        }

        void install() {
            Runnable hookBars = () -> installIdleFadeOnControlBars(pane);
            pane.skinProperty().addListener((obs, ov, nv) -> Platform.runLater(hookBars));
            pane.sceneProperty().addListener((obs, ov, nv) -> {
                if (nv == null) {
                    stop();
                } else {
                    Platform.runLater(hookBars);
                }
            });
            Platform.runLater(hookBars);

            pane.vvalueProperty().addListener((obs, ov, nv) -> {
                if (!animating) {
                    targetVvalue = nv.doubleValue();
                }
                awakenBars(pane);
            });

            pane.addEventFilter(ScrollEvent.SCROLL, event -> {
                awakenBars(pane);
                if (hasScrollableChildBetween(event.getTarget(), pane)) {
                    return;
                }
                if (outerScrollBlocked) {
                    event.consume();
                    return;
                }
                if (Motion.isReduceMotion()
                        || event.isInertia()
                        || event.isDirect()
                        || Math.abs(event.getDeltaY()) < 0.1) {
                    return;
                }
                Node content = pane.getContent();
                if (content == null) {
                    return;
                }
                double contentH = content.getLayoutBounds().getHeight();
                double viewportH = pane.getViewportBounds().getHeight();
                if (contentH <= viewportH + 1.0) {
                    return;
                }
                double base = animating ? targetVvalue : pane.getVvalue();
                targetVvalue = computeNextVvalue(base, event.getDeltaY(), contentH, viewportH);
                start();
                event.consume();
            });
        }

        private void setOuterScrollBlocked(boolean blocked) {
            outerScrollBlocked = blocked;
        }

        /**
         * Let an inner reader/list consume its own wheel events instead of moving
         * the workspace that happens to contain it.
         */
        private boolean hasScrollableChildBetween(Object target, ScrollPane outerPane) {
            if (!(target instanceof Node node)) {
                return false;
            }
            Node current = node;
            while (current != null && current != outerPane) {
                if (current instanceof ScrollPane || current instanceof ListView<?>) {
                    return true;
                }
                current = current.getParent();
            }
            return false;
        }

        private void start() {
            if (!animating) {
                animating = true;
                FrameClock.getInstance().register(frameListener);
            }
        }

        private void stop() {
            if (animating) {
                animating = false;
                FrameClock.getInstance().unregister(frameListener);
            }
        }

        private void onFrame(double dtSeconds, long nowNanos) {
            double next = advanceTowardTarget(pane.getVvalue(), targetVvalue, dtSeconds);
            pane.setVvalue(next);
            if (Math.abs(targetVvalue - next) < 1e-4) {
                pane.setVvalue(targetVvalue);
                stop();
            }
        }
    }
}
