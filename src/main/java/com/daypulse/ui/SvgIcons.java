package com.daypulse.ui;

import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Consistent vector icon set based on Lucide 24x24 grid geometry (ISC License —
 * see {@code /licenses/LUCIDE_LICENSE.txt}). Replaces emoji and text glyphs with crisp,
 * theme-reactive {@link SVGPath} nodes.
 */
public final class SvgIcons {

    public enum Icon {
        SUN("M12 2v2 M12 20v2 M4.93 4.93l1.41 1.41 M17.66 17.66l1.41 1.41 M2 12h2 M20 12h2 M6.34 17.66l-1.41 1.41 M19.07 4.93l-1.41 1.41 M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", false),
        MOON("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z", false),
        BOOK_OPEN("M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z", false),
        FLAME("M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z", false),
        COFFEE("M10 2v2 M14 2v2 M16 8a1 1 0 0 1 1 1v8a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1h14a4 4 0 1 1 0 8h-1 M6 2v2", false),
        RADIO("M4.9 19.1C1 15.2 1 8.8 4.9 4.9 M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5 M14 12a2 2 0 1 1-4 0 2 2 0 0 1 4 0z M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5 M19.1 4.9C23 8.8 23 15.1 19.1 19", false),
        SPARKLES("M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z M20 3v4 M22 5h-4 M4 17v2 M5 18H3", false),
        PLAY("M6 4l14 8-14 8V4z", true),
        PAUSE("M6 4h4v16H6z M14 4h4v16h-4z", true),
        SKIP_BACK("M19 20L9 12l10-8v16z M5 19V5", false),
        SKIP_FORWARD("M5 4l10 8-10 8V4z M19 5v14", false),
        HEART("M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z", false),
        HEART_FILLED("M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z", true),
        VOLUME("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z M16 9a5 5 0 0 1 0 6 M19.364 18.364a9 9 0 0 0 0-12.728", false),
        VOLUME_MUTE("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z M22 9l-6 6 M16 9l6 6", false),
        CLOSE("M18 6L6 18 M6 6l12 12", false),
        PLUS("M5 12h14 M12 5v14", false),
        MINUS("M5 12h14", false),
        CHECK("M20 6L9 17l-5-5", false),
        SETTINGS("M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", false),
        SLIDERS("M21 4h-7 M10 4H3 M21 12h-9 M8 12H3 M21 20h-5 M12 20H3 M14 2v4 M8 10v4 M16 18v4", false),
        CHEVRON_DOWN("M6 9l6 6 6-6", false),
        CHEVRON_LEFT("M15 18l-6-6 6-6", false),
        CHEVRON_RIGHT("M9 18l6-6-6-6", false),
        REFRESH("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5", false),
        SEARCH("M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M21 21l-4.3-4.3", false),
        TRASH("M3 6h18 M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6 M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2", false),
        DOWNLOAD("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5 M12 15V3", false),
        UPLOAD("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M17 8l-5-5-5 5 M12 3v12", false),
        PRINTER("M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2 M6 9V3h12v6 M6 14h12v8H6z", false),
        EXTERNAL_LINK("M15 3h6v6 M10 14L21 3 M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6", false),
        CLOCK("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M12 6v6l4 2", false),
        ALERT_TRIANGLE("M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z M12 9v4 M12 17h.01", false),
        ACTIVITY("M22 12h-4l-3 9L9 3l-3 9H2", false),
        WIFI_OFF("M12 20h.01 M8.5 16.429a5 5 0 0 1 7 0 M5 12.859a10 10 0 0 1 5.17-2.69 M19 12.859a10 10 0 0 0-2.007-1.523 M2 8.82a15 15 0 0 1 4.177-2.643 M22 8.82a15 15 0 0 0-11.288-3.764 M2 2l20 20", false),
        KEY("M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4", false),
        SEND("M22 2L11 13 M22 2l-7 20-4-9-9-4 20-7z", false),
        FILE_TEXT("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6 M16 13H8 M16 17H8 M10 9H8", false),
        CHECK_SQUARE("M9 11l3 3L22 4 M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11", false);

        private final String pathData;
        private final boolean filled;

        Icon(String pathData, boolean filled) {
            this.pathData = pathData;
            this.filled = filled;
        }

        public String pathData() {
            return pathData;
        }

        public boolean filled() {
            return filled;
        }
    }

    private SvgIcons() {
    }

    public static SVGPath of(Icon icon) {
        return of(icon, 16.0);
    }

    /**
     * Creates a theme-styled {@link SVGPath} scaled cleanly from its 24x24 Lucide coordinate box
     * to {@code targetPx} while preserving round stroke caps and joins.
     */
    public static SVGPath of(Icon icon, double targetPx) {
        SVGPath svg = new SVGPath();
        svg.setContent(icon.pathData());
        double scale = Math.max(0.4, targetPx / 24.0);
        svg.setScaleX(scale);
        svg.setScaleY(scale);
        if (icon.filled()) {
            svg.getStyleClass().add("svg-icon-filled");
        } else {
            svg.setFill(Color.TRANSPARENT);
            svg.setStrokeWidth(1.9);
            svg.setStrokeLineCap(StrokeLineCap.ROUND);
            svg.setStrokeLineJoin(StrokeLineJoin.ROUND);
            svg.getStyleClass().add("svg-icon-stroke");
        }
        return svg;
    }

    /**
     * Wraps an {@link SVGPath} inside a fixed {@code targetPx x targetPx} {@link Group}
     * so layout containers measure crisp target icon bounds consistently.
     */
    public static Group sized(Icon icon, double targetPx) {
        SVGPath svg = of(icon, targetPx);
        return new Group(svg);
    }
}
