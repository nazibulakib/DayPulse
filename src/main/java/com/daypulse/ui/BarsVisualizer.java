package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import com.daypulse.abstracts.Visualizer;

/**
 * Vertical rounded-bar spectrum visualizer.
 */
public class BarsVisualizer extends Visualizer {

    private static final Color SECONDARY_DARK = Color.web("#A78BFA");
    private static final Color SECONDARY_LIGHT = Color.web("#B45309");

    private LinearGradient cachedGradient;
    private Color cachedAccent;
    private ThemeMode cachedTheme;
    private double cachedBaseline = -1.0;
    private double cachedMaxH = -1.0;

    public BarsVisualizer() {
        super("Bars");
    }

    @Override
    protected void drawFrame(
            GraphicsContext gc,
            double width,
            double height,
            float[] bands,
            ThemeMode themeMode,
            Color accent) {
        int barCount = 32;
        double padX = 12.0;
        double usableW = Math.max(20.0, width - padX * 2);
        double step = usableW / barCount;
        double barW = Math.max(3.0, step * 0.62);
        double maxH = height * 0.78;
        double baseline = height * 0.90;

        if (cachedGradient == null
                || cachedTheme != themeMode
                || !accent.equals(cachedAccent)
                || Math.abs(baseline - cachedBaseline) > 0.5
                || Math.abs(maxH - cachedMaxH) > 0.5) {
            Color secondary = themeMode == ThemeMode.DARK ? SECONDARY_DARK : SECONDARY_LIGHT;
            cachedGradient = new LinearGradient(
                    0, baseline - maxH, 0, baseline, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, secondary),
                    new Stop(1.0, accent));
            cachedAccent = accent;
            cachedTheme = themeMode;
            cachedBaseline = baseline;
            cachedMaxH = maxH;
        }
        gc.setFill(cachedGradient);

        // Compress active FFT spectrum focus across 0..42 bands so compressed radio streams fill all 32 bars evenly.
        int usableBins = Math.min(bands.length, 44);
        for (int i = 0; i < barCount; i++) {
            int startBin = (i * usableBins) / barCount;
            int endBin = Math.max(startBin + 1, ((i + 1) * usableBins) / barCount);
            float peak = 0.0f;
            for (int b = startBin; b < endBin && b < bands.length; b++) {
                if (bands[b] > peak) {
                    peak = bands[b];
                }
            }
            double bh = Math.max(3.5, peak * maxH);
            double x = padX + i * step + (step - barW) * 0.5;
            gc.fillRoundRect(x, baseline - bh, barW, bh, 4, 4);
        }
    }
}
