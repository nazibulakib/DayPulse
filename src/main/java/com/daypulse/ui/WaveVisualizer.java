package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import com.daypulse.abstracts.Visualizer;

/**
 * Smooth symmetric waveform line visualizer.
 */
public class WaveVisualizer extends Visualizer {

    private static final Color SECONDARY_DARK = Color.web("#A78BFA");
    private static final Color SECONDARY_LIGHT = Color.web("#B45309");

    private LinearGradient cachedStroke;
    private Color cachedAccent;
    private ThemeMode cachedTheme;

    public WaveVisualizer() {
        super("Wave");
    }

    @Override
    protected void drawFrame(
            GraphicsContext gc,
            double width,
            double height,
            float[] bands,
            ThemeMode themeMode,
            Color accent) {
        int pts = 56;
        double padX = 12.0;
        double step = (width - padX * 2) / (pts - 1);
        double midY = height * 0.52;
        double amp = height * 0.36;

        if (cachedStroke == null || cachedTheme != themeMode || !accent.equals(cachedAccent)) {
            Color secondary = themeMode == ThemeMode.DARK ? SECONDARY_DARK : SECONDARY_LIGHT;
            cachedStroke = new LinearGradient(
                    0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, accent),
                    new Stop(1.0, secondary));
            cachedAccent = accent;
            cachedTheme = themeMode;
        }
        gc.setStroke(cachedStroke);
        gc.setLineWidth(2.6);
        gc.setLineCap(StrokeLineCap.ROUND);

        int usableBins = Math.min(bands.length, 44);
        gc.beginPath();
        for (int i = 0; i < pts; i++) {
            int bin = (i * (usableBins - 1)) / (pts - 1);
            float mag = bands[Math.min(bands.length - 1, bin)];
            double window = Math.sin((i / (double) (pts - 1)) * Math.PI);
            double sign = (i % 2 == 0) ? -1.0 : 1.0;
            double offset = mag <= 0.045f ? 0.0 : sign * mag * amp * (0.35 + 0.65 * window);
            double x = padX + i * step;
            double y = midY + offset;
            if (i == 0) {
                gc.moveTo(x, y);
            } else {
                gc.lineTo(x, y);
            }
        }
        gc.stroke();
    }
}
