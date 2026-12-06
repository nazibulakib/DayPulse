package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.sound.SpectrumNormalizer;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * Abstract base class for polymorphic SoundPulse spectrum visualizers.
 * Subclasses render smoothed normalized magnitudes in distinct visual styles.
 */
public abstract class Visualizer {

    private static final Color DEFAULT_ACCENT_DARK = Color.web("#F472B6");
    private static final Color DEFAULT_ACCENT_LIGHT = Color.web("#BE185D");

    private final String name;
    protected final float[] smoothed = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private final float[] idleFrame = new float[SpectrumNormalizer.DEFAULT_BANDS];

    protected Visualizer(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    /**
     * Updates smoothed bands from the latest spectrum snapshot (or generates an idle wave when paused)
     * and delegates rendering to {@link #drawFrame}.
     */
    public final void render(
            GraphicsContext gc,
            double width,
            double height,
            float[] latestBands,
            boolean playing,
            double elapsedSeconds,
            boolean reduceMotion,
            ThemeMode themeMode,
            Color accentColor) {
        if (reduceMotion) {
            for (int i = 0; i < smoothed.length; i++) {
                smoothed[i] = playing ? 0.25f : 0.08f;
            }
        } else if (playing && latestBands != null && latestBands.length > 0) {
            SpectrumNormalizer.smoothInto(smoothed, latestBands, 0.55f, 0.18f);
        } else {
            for (int i = 0; i < idleFrame.length; i++) {
                idleFrame[i] = (float) (0.07 + 0.06 * Math.sin(elapsedSeconds * 1.4 + i * 0.28));
            }
            SpectrumNormalizer.smoothInto(smoothed, idleFrame, 0.25f, 0.16f);
        }

        Color effectiveAccent = accentColor != null
                ? accentColor
                : (themeMode == ThemeMode.DARK ? DEFAULT_ACCENT_DARK : DEFAULT_ACCENT_LIGHT);
        drawFrame(gc, width, height, smoothed, themeMode, effectiveAccent);
    }

    protected abstract void drawFrame(
            GraphicsContext gc,
            double width,
            double height,
            float[] bands,
            ThemeMode themeMode,
            Color accent);
}
