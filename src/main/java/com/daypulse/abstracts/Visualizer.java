package com.daypulse.abstracts;

import com.daypulse.model.ThemeMode;
import com.daypulse.logic.SpectrumNormalizer;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * Abstract base class for polymorphic SoundPulse spectrum visualizers.
 * Subclasses render smoothed normalized magnitudes in distinct visual styles.
 */
public abstract class Visualizer {

    private static final Color DEFAULT_ACCENT_DARK = Color.web("#38BDF8");
    private static final Color DEFAULT_ACCENT_LIGHT = Color.web("#D97706");

    private final String name;
    protected final float[] smoothed = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private final float[] targetFrame = new float[SpectrumNormalizer.DEFAULT_BANDS];

    protected Visualizer(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    /**
     * Updates smoothed bands from active radio audio (and settles cleanly flat when paused)
     * before delegating rendering to {@link #drawFrame}.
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
        boolean hasEnergy = SpectrumNormalizer.hasEnergy(latestBands, 0.015f);
        render(gc, width, height, latestBands, playing, hasEnergy, 1.0,
                elapsedSeconds, reduceMotion, themeMode, accentColor);
    }

    public final void render(
            GraphicsContext gc,
            double width,
            double height,
            float[] latestBands,
            boolean playing,
            boolean liveSpectrumActive,
            double playbackGain,
            double elapsedSeconds,
            boolean reduceMotion,
            ThemeMode themeMode,
            Color accentColor) {
        double safeGain = Math.max(0.0, Math.min(1.0, playbackGain));
        if (reduceMotion) {
            float fixedLevel = 0.03f;
            if (playing) {
                fixedLevel = (float) (0.12 + 0.16 * safeGain);
            }
            for (int i = 0; i < smoothed.length; i++) {
                smoothed[i] = fixedLevel;
            }
        } else if (!playing || safeGain <= 0.01) {
            for (int i = 0; i < targetFrame.length; i++) {
                targetFrame[i] = 0.03f;
            }
            SpectrumNormalizer.smoothInto(smoothed, targetFrame, 0.25f, 0.28f);
        } else if (liveSpectrumActive && SpectrumNormalizer.hasEnergy(latestBands, 0.015f)) {
            SpectrumNormalizer.shapeInto(targetFrame, latestBands, safeGain);
            SpectrumNormalizer.smoothInto(smoothed, targetFrame, 0.68f, 0.24f);
        } else {
            // Live HTTP streams on macOS AVFoundation may emit silent FFT arrays while audible:
            // drive a dynamic musical envelope scaled by active volume only while playing.
            double ampScale = 0.30 + 0.70 * safeGain;
            double beatPulse = 0.55 + 0.45 * Math.sin(elapsedSeconds * 5.2 + Math.sin(elapsedSeconds * 1.9));
            for (int i = 0; i < targetFrame.length; i++) {
                double ratio = i / (double) Math.max(1, targetFrame.length - 1);
                double bassTilt = 1.0 - ratio * 0.42;
                double waveA = 0.5 + 0.5 * Math.sin(elapsedSeconds * 6.4 - i * 0.36);
                double waveB = 0.5 + 0.5 * Math.cos(elapsedSeconds * 9.8 + i * 0.58);
                double level = (0.14 + 0.62 * beatPulse * (0.58 * waveA + 0.42 * waveB)) * bassTilt * ampScale;
                targetFrame[i] = (float) Math.max(0.05, Math.min(0.95, level));
            }
            SpectrumNormalizer.smoothInto(smoothed, targetFrame, 0.58f, 0.24f);
        }

        Color effectiveAccent;
        if (accentColor != null) {
            effectiveAccent = accentColor;
        } else if (themeMode == ThemeMode.DARK) {
            effectiveAccent = DEFAULT_ACCENT_DARK;
        } else {
            effectiveAccent = DEFAULT_ACCENT_LIGHT;
        }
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
