package com.daypulse.ui;

import javafx.scene.shape.SVGPath;

/**
 * Crisp vector {@link SVGPath} icon factory used across the shell, dock, and cards.
 */
public final class Icons {

    private Icons() {
    }

    /** Morning Pulse: sun horizon wave. */
    public static SVGPath sunPulse() {
        return path("M12 4.5a1 1 0 0 1 1 1v1.7a1 1 0 1 1-2 0V5.5a1 1 0 0 1 1-1Zm0 4.2a4.5 4.5 0 0 1 4.46 3.9l-2.06.01a2.5 2.5 0 0 0-4.8 0H7.54A4.5 4.5 0 0 1 12 8.7Zm-6.36-1.56a1 1 0 0 1 1.41 0l1.2 1.2a1 1 0 0 1-1.41 1.42l-1.2-1.2a1 1 0 0 1 0-1.42Zm12.72 0a1 1 0 0 1 0 1.42l-1.2 1.2a1 1 0 0 1-1.41-1.42l1.2-1.2a1 1 0 0 1 1.41 0ZM4 15.5h3.2l1.6-2.9 2.2 4.8 2.1-5.6 1.8 3.7H20a1 1 0 1 1 0 2h-5.7a1 1 0 0 1-.9-.56l-.86-1.76-1.92 5.12a1 1 0 0 1-1.84.03l-1.7-3.7-1.02 1.85A1 1 0 0 1 5.2 17.5H4a1 1 0 1 1 0-2Z", 0.95);
    }

    /** VeriRead: calm editorial page with signal bars. */
    public static SVGPath articleRead() {
        return path("M6 3.5h12A2.5 2.5 0 0 1 20.5 6v12a2.5 2.5 0 0 1-2.5 2.5H6A2.5 2.5 0 0 1 3.5 18V6A2.5 2.5 0 0 1 6 3.5Zm0 2a.5.5 0 0 0-.5.5v12a.5.5 0 0 0 .5.5h12a.5.5 0 0 0 .5-.5V6a.5.5 0 0 0-.5-.5H6Zm2.5 3h7a1 1 0 1 1 0 2h-7a1 1 0 1 1 0-2Zm0 4h7a1 1 0 1 1 0 2h-7a1 1 0 1 1 0-2Zm0 4h4.5a1 1 0 1 1 0 2H8.5a1 1 0 1 1 0-2Z", 0.92);
    }

    /** CookShift: warm pot & steam / flame silhouette. */
    public static SVGPath cookingFlame() {
        return path("M12.7 3.3c.3 2.1-1.2 3.4-2.1 4.8-.8 1.2-.5 2.4.4 3.2.5-.9 1.6-1.6 2.4-2.5 1.8 1.6 3.1 3.8 2.6 6.4-.5 2.7-2.8 4.8-5.6 5.1-3.3.3-6.2-2.1-6.4-5.4-.2-2.6 1.2-5 3.1-6.8 1.6-1.5 3.7-2.8 5.6-4.8ZM6 19.2a1 1 0 0 1 1-1h10a1 1 0 1 1 0 2H7a1 1 0 0 1-1-1Z", 0.95);
    }

    /** Study &amp; Focus: calm checklist &amp; focus check glyph. */
    public static SVGPath vitalityFocus() {
        return path("M5 8.5h11a1 1 0 0 1 1 1v4.2a5.5 5.5 0 0 1-5.5 5.5h-2A5.5 5.5 0 0 1 4 13.7V9.5a1 1 0 0 1 1-1Zm12 1.5h1.2A2.8 2.8 0 0 1 21 12.8a2.8 2.8 0 0 1-2.8 2.8H17v-2h1.2a.8.8 0 0 0 0-1.6H17V10ZM8.8 4.2a1 1 0 0 1 1.4 0c.7.7.7 1.8 0 2.5a1 1 0 1 1-1.4-1.4.4.4 0 0 0 0-.6 1 1 0 0 1 0-.5Zm4 0a1 1 0 0 1 1.4 0c.7.7.7 1.8 0 2.5a1 1 0 1 1-1.4-1.4.4.4 0 0 0 0-.6 1 1 0 0 1 0-.5Z", 0.95);
    }

    /** SoundPulse: balanced audio equalizer bars. */
    public static SVGPath soundBars() {
        return path("M5 10.5a1 1 0 0 1 1 1v3a1 1 0 1 1-2 0v-3a1 1 0 0 1 1-1Zm3.5-3.5a1 1 0 0 1 1 1v10a1 1 0 1 1-2 0V8a1 1 0 0 1 1-1ZM12 4.5a1 1 0 0 1 1 1v13a1 1 0 1 1-2 0v-13a1 1 0 0 1 1-1Zm3.5 3.5a1 1 0 0 1 1 1v8a1 1 0 1 1-2 0V9a1 1 0 0 1 1-1Zm3.5 2.5a1 1 0 0 1 1 1v3a1 1 0 1 1-2 0v-3a1 1 0 0 1 1-1Z", 0.95);
    }

    /** Daily Digest: sparkles / briefing card. */
    public static SVGPath digestBrief() {
        return path("M12 3.5 13.9 8.6 19 10.5l-5.1 1.9L12 17.5l-1.9-5.1L5 10.5l5.1-1.9L12 3.5Zm6.2 12.2.9 2.3 2.3.9-2.3.9-.9 2.3-.9-2.3-2.3-.9 2.3-.9.9-2.3ZM5.8 15.7l.7 1.7 1.7.7-1.7.7-.7 1.7-.7-1.7-1.7-.7 1.7-.7.7-1.7Z", 0.9);
    }

    /** Theme sun/moon icon. */
    public static SVGPath themeIcon(boolean darkActive) {
        if (darkActive) {
            return path("M12 4.5a1 1 0 0 1 1 1v1.5a1 1 0 1 1-2 0V5.5a1 1 0 0 1 1-1Zm0 12.5a1 1 0 0 1 1 1v1.5a1 1 0 1 1-2 0V18a1 1 0 0 1 1-1Zm7.5-5a1 1 0 0 1-1 1H17a1 1 0 1 1 0-2h1.5a1 1 0 0 1 1 1ZM7 12a1 1 0 0 1-1 1H4.5a1 1 0 1 1 0-2H6a1 1 0 0 1 1 1Zm9.66-4.66a1 1 0 0 1 0 1.41l-1.06 1.06a1 1 0 1 1-1.41-1.41l1.06-1.06a1 1 0 0 1 1.41 0Zm-7.88 7.88a1 1 0 0 1 0 1.41l-1.06 1.06a1 1 0 0 1-1.41-1.41l1.06-1.06a1 1 0 0 1 1.41 0Zm7.88 1.41a1 1 0 0 1-1.41 0l-1.06-1.06a1 1 0 0 1 1.41-1.41l1.06 1.06a1 1 0 0 1 0 1.41ZM8.78 8.78a1 1 0 0 1-1.41 0L6.3 7.72a1 1 0 0 1 1.41-1.41l1.07 1.06a1 1 0 0 1 0 1.41ZM12 8.5a3.5 3.5 0 1 1 0 7 3.5 3.5 0 0 1 0-7Z", 0.78);
        }
        return path("M14.2 4.3a7.8 7.8 0 0 0 5.5 11.4 8 8 0 1 1-9.4-11.2 1 1 0 0 1 1.2.4 7.7 7.7 0 0 0 2.7-.6Z", 0.78);
    }

    /** Close (X) icon. */
    public static SVGPath closeIcon() {
        return path("M6.7 5.3a1 1 0 0 1 1.4 0L12 9.2l3.9-3.9a1 1 0 1 1 1.4 1.4L13.4 10.6l3.9 3.9a1 1 0 0 1-1.4 1.4L12 12l-3.9 3.9a1 1 0 0 1-1.4-1.4l3.9-3.9-3.9-3.9a1 1 0 0 1 0-1.4Z", 0.75);
    }

    /** Settings gear icon. */
    public static SVGPath settingsGear() {
        return path("M10.4 3.5h3.2l.5 2c.5.18.96.45 1.38.78l1.94-.64 1.6 2.77-1.45 1.38c.06.39.09.79.09 1.2s-.03.82-.09 1.21l1.45 1.38-1.6 2.77-1.94-.64c-.42.33-.88.6-1.38.78l-.5 2h-3.2l-.5-2a6.4 6.4 0 0 1-1.38-.78l-1.94.64-1.6-2.77 1.45-1.38A6.5 6.5 0 0 1 6.34 11c0-.41.03-.81.09-1.21L4.98 8.4l1.6-2.77 1.94.64c.42-.33.88-.6 1.38-.78l.5-2ZM12 8.4a2.6 2.6 0 1 0 0 5.2 2.6 2.6 0 0 0 0-5.2Z", 0.78);
    }

    /** Dev/demo sliders icon. */
    public static SVGPath slidersDemo() {
        return path("M5 6.5h14a1 1 0 1 1 0 2H5a1 1 0 1 1 0-2Zm0 4.5h14a1 1 0 1 1 0 2H5a1 1 0 1 1 0-2Zm0 4.5h14a1 1 0 1 1 0 2H5a1 1 0 1 1 0-2ZM9 5.5a2 2 0 1 1 0 4 2 2 0 0 1 0-4Zm6 4.5a2 2 0 1 1 0 4 2 2 0 0 1 0-4Zm-4 4.5a2 2 0 1 1 0 4 2 2 0 0 1 0-4Z", 0.78);
    }

    public static SVGPath playIcon() {
        return path("M7.5 5.2a1 1 0 0 1 1.52-.85l10.2 6.8a1 1 0 0 1 0 1.66l-10.2 6.8A1 1 0 0 1 7.5 18.8V5.2Z", 0.78);
    }

    public static SVGPath pauseIcon() {
        return path("M6.8 5.2a1 1 0 0 1 1-1h2.4a1 1 0 0 1 1 1v13.6a1 1 0 0 1-1 1H7.8a1 1 0 0 1-1-1V5.2Zm6 0a1 1 0 0 1 1-1h2.4a1 1 0 0 1 1 1v13.6a1 1 0 0 1-1 1h-2.4a1 1 0 0 1-1-1V5.2Z", 0.78);
    }

    public static SVGPath prevIcon() {
        return path("M6 5.5a1 1 0 0 1 1 1v11a1 1 0 1 1-2 0v-11a1 1 0 0 1 1-1Zm12.4.7a1 1 0 0 1 1.6.8v10a1 1 0 0 1-1.6.8l-7.2-5a1 1 0 0 1 0-1.6l7.2-5Z", 0.74);
    }

    public static SVGPath nextIcon() {
        return path("M18 5.5a1 1 0 0 1 1 1v11a1 1 0 1 1-2 0v-11a1 1 0 0 1 1-1ZM5.6 6.2a1 1 0 0 0-1.6.8v10a1 1 0 0 0 1.6.8l7.2-5a1 1 0 0 0 0-1.6l-7.2-5Z", 0.74);
    }

    public static SVGPath heartIcon(boolean filled) {
        if (filled) {
            return path("M12 20.3s-6.8-4.4-8.9-8.5C1.5 8.7 3.5 5 7.2 5c2.1 0 3.7 1.1 4.8 2.6C13.1 6.1 14.7 5 16.8 5 20.5 5 22.5 8.7 20.9 11.8c-2.1 4.1-8.9 8.5-8.9 8.5Z", 0.78);
        }
        return path("M16.8 5c-2.1 0-3.7 1.2-4.8 2.8C10.9 6.2 9.3 5 7.2 5 3.6 5 1.7 8.6 3.2 11.8 5.2 15.8 12 20 12 20s6.8-4.2 8.8-8.2C22.3 8.6 20.4 5 16.8 5Zm2.2 6c-1.5 2.9-5.8 6-7 6.8-1.2-.8-5.5-3.9-7-6.8-.9-1.9.3-4 2.2-4 1.6 0 2.9 1.1 3.9 2.7h1.8c1-1.6 2.3-2.7 3.9-2.7 1.9 0 3.1 2.1 2.2 4Z", 0.78);
    }

    public static SVGPath playlistIcon() {
        return path("M4 7h11a1 1 0 1 1 0 2H4a1 1 0 1 1 0-2Zm0 4.5h11a1 1 0 1 1 0 2H4a1 1 0 1 1 0-2Zm0 4.5h7a1 1 0 1 1 0 2H4a1 1 0 1 1 0-2Zm13-2a1 1 0 0 1 2 0v2h2a1 1 0 1 1 0 2h-2v2a1 1 0 1 1-2 0v-2h-2a1 1 0 1 1 0-2h2v-2Z", 0.78);
    }

    public static SVGPath volumeIcon(boolean muted) {
        if (muted) {
            return path("M4.5 9.5h3.2L12.5 5.4a.8.8 0 0 1 1.3.6v12a.8.8 0 0 1-1.3.6l-4.8-4.1H4.5a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1Zm12.3.3a1 1 0 0 1 1.4 0L19.5 11l1.3-1.2a1 1 0 1 1 1.4 1.4L20.9 12.4l1.3 1.3a1 1 0 0 1-1.4 1.4l-1.3-1.3-1.3 1.3a1 1 0 0 1-1.4-1.4l1.3-1.3-1.3-1.2a1 1 0 0 1 0-1.4Z", 0.74);
        }
        return path("M4.5 9.5h3.2L12.5 5.4a.8.8 0 0 1 1.3.6v12a.8.8 0 0 1-1.3.6l-4.8-4.1H4.5a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1Zm12-1a6 6 0 0 1 0 7.1 1 1 0 1 1-1.6-1.2 4 4 0 0 0 0-4.7 1 1 0 1 1 1.6-1.2Zm2.8-2.4a9.5 9.5 0 0 1 0 11.8 1 1 0 1 1-1.6-1.2 7.5 7.5 0 0 0 0-9.4 1 1 0 1 1 1.6-1.2Z", 0.74);
    }

    private static SVGPath path(String data, double scale) {
        SVGPath svg = new SVGPath();
        svg.setContent(data);
        svg.setScaleX(scale);
        svg.setScaleY(scale);
        svg.getStyleClass().add("icon-svg");
        return svg;
    }
}
