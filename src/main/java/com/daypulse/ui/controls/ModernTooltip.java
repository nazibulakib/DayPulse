package com.daypulse.ui.controls;

import com.daypulse.ui.Motion;
import javafx.scene.Node;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;

/**
 * Factory and helper for theme-styled tooltips with subtle delayed reveal and
 * motion-aware entrance fades.
 */
public final class ModernTooltip {

    public static final double DEFAULT_SHOW_DELAY_MS = 320.0;
    public static final double DEFAULT_HIDE_DELAY_MS = 90.0;
    public static final double DEFAULT_SHOW_DURATION_MS = 6500.0;

    private ModernTooltip() {
    }

    /**
     * Computes effective tooltip show delay respecting Reduce Motion.
     */
    public static double effectiveShowDelayMs(boolean reduceMotion) {
        return reduceMotion ? 60.0 : DEFAULT_SHOW_DELAY_MS;
    }

    /**
     * Creates a styled {@link Tooltip} with consistent typography, wrapping,
     * delayed reveal, and subtle GPU entrance fade on display.
     */
    public static Tooltip create(String text) {
        Tooltip tooltip = new Tooltip(text == null ? "" : text);
        tooltip.getStyleClass().add("dp-tooltip");
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(260);
        tooltip.setShowDelay(Duration.millis(effectiveShowDelayMs(Motion.isReduceMotion())));
        tooltip.setHideDelay(Duration.millis(DEFAULT_HIDE_DELAY_MS));
        tooltip.setShowDuration(Duration.millis(DEFAULT_SHOW_DURATION_MS));

        tooltip.setOnShown(e -> {
            tooltip.setShowDelay(Duration.millis(effectiveShowDelayMs(Motion.isReduceMotion())));
            if (tooltip.getSkin() != null) {
                Node skinNode = tooltip.getSkin().getNode();
                if (skinNode != null) {
                    Motion.fadeIn(skinNode, Motion.FAST, null);
                }
            }
        });
        return tooltip;
    }

    /**
     * Creates a styled {@link Tooltip} with an accompanying graphic icon and attaches it to {@code target}.
     */
    public static Tooltip install(Node target, String text) {
        Tooltip tooltip = create(text);
        if (target != null) {
            Tooltip.install(target, tooltip);
        }
        return tooltip;
    }

    /**
     * Creates a styled {@link Tooltip} pairing text with a crisp Lucide {@link SvgIcons.Icon}.
     */
    public static Tooltip create(String text, SvgIcons.Icon icon) {
        Tooltip tooltip = create(text);
        if (icon != null) {
            tooltip.setGraphic(SvgIcons.sized(icon, 13));
            tooltip.setGraphicTextGap(6);
        }
        return tooltip;
    }
}
