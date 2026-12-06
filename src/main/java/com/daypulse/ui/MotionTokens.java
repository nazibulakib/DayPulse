package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/**
 * Motion constants and reusable animation helpers delegating to {@link Motion}.
 * All helpers respect the global {@code reduceMotion} accessibility preference.
 */
public final class MotionTokens {

    public static final Duration INSTANT = Motion.INSTANT;
    public static final Duration FAST = Motion.FAST;
    public static final Duration BASE = Motion.BASE;
    public static final Duration SLOW = Motion.SLOW;
    public static final Duration THEME_CROSSFADE = Motion.THEME_CROSSFADE;
    public static final double PARALLAX_SLIDE_PX = 24.0;
    public static final double PRESS_SCALE = 0.97;

    public static final Interpolator EASE_OUT = Motion.DECELERATE;
    public static final Interpolator EASE_BOTH = Motion.EMPHASIZED;

    private MotionTokens() {
    }

    /**
     * Installs tactile 0.97 press-scale feedback on interactive buttons or cards.
     *
     * @param node target interactive node
     * @param reduceMotionProvider supplies whether Reduce Motion is active
     */
    public static void installPressScale(Node node, java.util.function.BooleanSupplier reduceMotionProvider) {
        node.setOnMousePressed(e -> {
            if (reduceMotionProvider.getAsBoolean() || Motion.isReduceMotion()) {
                return;
            }
            animateScale(node, PRESS_SCALE, FAST);
        });
        node.setOnMouseReleased(e -> animateScale(node, 1.0, FAST));
        node.setOnMouseExited(e -> {
            if (node.getScaleX() != 1.0) {
                animateScale(node, 1.0, FAST);
            }
        });
    }

    private static void animateScale(Node node, double target, Duration duration) {
        ScaleTransition st = new ScaleTransition(duration, node);
        st.setToX(target);
        st.setToY(target);
        st.setInterpolator(Motion.DECELERATE);
        st.play();
    }

    /**
     * Animates a workspace transition using GPU translate + opacity (with Speed cache during transit).
     * Under Reduce Motion, performs an instant/calm crossfade with no spatial translation.
     */
    public static ParallelTransition transitionWorkspace(
            Node outgoing,
            Node incoming,
            boolean forward,
            boolean reduceMotion,
            Runnable onFinished) {
        boolean reduced = reduceMotion || Motion.isReduceMotion();
        double direction = forward ? 1.0 : -1.0;

        Motion.enableSpeedCache(incoming);
        incoming.setOpacity(0.0);
        incoming.setTranslateX(reduced ? 0.0 : direction * PARALLAX_SLIDE_PX);

        Duration fadeDuration = reduced ? INSTANT : BASE;
        FadeTransition fadeIn = new FadeTransition(fadeDuration, incoming);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.setInterpolator(Motion.DECELERATE);

        ParallelTransition group = new ParallelTransition(fadeIn);

        if (!reduced) {
            TranslateTransition slideIn = new TranslateTransition(BASE, incoming);
            slideIn.setFromX(direction * PARALLAX_SLIDE_PX);
            slideIn.setToX(0.0);
            slideIn.setInterpolator(Motion.EMPHASIZED);
            group.getChildren().add(slideIn);
        }

        if (outgoing != null && outgoing != incoming) {
            Motion.enableSpeedCache(outgoing);
            FadeTransition fadeOut = new FadeTransition(fadeDuration, outgoing);
            fadeOut.setFromValue(outgoing.getOpacity());
            fadeOut.setToValue(0.0);
            fadeOut.setInterpolator(Motion.ACCELERATE);
            group.getChildren().add(fadeOut);

            if (!reduced) {
                TranslateTransition slideOut = new TranslateTransition(BASE, outgoing);
                slideOut.setFromX(0.0);
                slideOut.setToX(-direction * PARALLAX_SLIDE_PX);
                slideOut.setInterpolator(Motion.EMPHASIZED);
                group.getChildren().add(slideOut);
            }
        }

        group.setOnFinished(e -> {
            if (outgoing != null && outgoing != incoming) {
                outgoing.setTranslateX(0.0);
                outgoing.setOpacity(1.0);
                Motion.clearSpeedCache(outgoing);
            }
            incoming.setTranslateX(0.0);
            incoming.setOpacity(1.0);
            Motion.clearSpeedCache(incoming);
            if (onFinished != null) {
                onFinished.run();
            }
        });
        group.play();
        return group;
    }
}
