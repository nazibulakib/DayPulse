package com.daypulse.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/**
 * Motion constants and reusable animation helpers for DayPulse.
 * All helpers respect the global {@code reduceMotion} accessibility preference.
 */
public final class MotionTokens {

    public static final Duration FAST = Duration.millis(150);
    public static final Duration BASE = Duration.millis(300);
    public static final Duration SLOW = Duration.millis(600);
    public static final Duration THEME_CROSSFADE = Duration.millis(1500);
    public static final double PARALLAX_SLIDE_PX = 24.0;
    public static final double PRESS_SCALE = 0.97;

    public static final Interpolator EASE_OUT = Interpolator.EASE_OUT;
    public static final Interpolator EASE_BOTH = Interpolator.EASE_BOTH;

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
            if (reduceMotionProvider.getAsBoolean()) {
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
        st.setInterpolator(EASE_OUT);
        st.play();
    }

    /**
     * Animates a workspace transition with crossfade and a 24 px parallax slide (300 ms).
     * Under Reduce Motion, performs a quick calm fade with no spatial translation.
     */
    public static ParallelTransition transitionWorkspace(
            Node outgoing,
            Node incoming,
            boolean forward,
            boolean reduceMotion,
            Runnable onFinished) {
        double direction = forward ? 1.0 : -1.0;

        incoming.setOpacity(0.0);
        incoming.setTranslateX(reduceMotion ? 0.0 : direction * PARALLAX_SLIDE_PX);

        Duration fadeDuration = reduceMotion ? FAST : BASE;
        FadeTransition fadeIn = new FadeTransition(fadeDuration, incoming);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.setInterpolator(EASE_OUT);

        ParallelTransition group = new ParallelTransition(fadeIn);

        if (!reduceMotion) {
            TranslateTransition slideIn = new TranslateTransition(BASE, incoming);
            slideIn.setFromX(direction * PARALLAX_SLIDE_PX);
            slideIn.setToX(0.0);
            slideIn.setInterpolator(EASE_BOTH);
            group.getChildren().add(slideIn);
        }

        if (outgoing != null && outgoing != incoming) {
            FadeTransition fadeOut = new FadeTransition(fadeDuration, outgoing);
            fadeOut.setFromValue(outgoing.getOpacity());
            fadeOut.setToValue(0.0);
            fadeOut.setInterpolator(EASE_BOTH);
            group.getChildren().add(fadeOut);

            if (!reduceMotion) {
                TranslateTransition slideOut = new TranslateTransition(BASE, outgoing);
                slideOut.setFromX(0.0);
                slideOut.setToX(-direction * PARALLAX_SLIDE_PX);
                slideOut.setInterpolator(EASE_BOTH);
                group.getChildren().add(slideOut);
            }
        }

        group.setOnFinished(e -> {
            if (outgoing != null && outgoing != incoming) {
                outgoing.setTranslateX(0.0);
                outgoing.setOpacity(1.0);
            }
            incoming.setTranslateX(0.0);
            incoming.setOpacity(1.0);
            if (onFinished != null) {
                onFinished.run();
            }
        });
        group.play();
        return group;
    }
}
