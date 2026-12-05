package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;

/**
 * Smooth symmetric waveform line visualizer.
 */
public class WaveVisualizer extends Visualizer {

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
        int pts = 48;
        double padX = 12.0;
        double step = (width - padX * 2) / (pts - 1);
        double midY = height * 0.52;
        double amp = height * 0.36;

        Color secondary = themeMode == ThemeMode.DARK ? Color.web("#6EE7B7") : Color.web("#047857");
        gc.setStroke(new LinearGradient(
                0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, accent),
                new Stop(1.0, secondary)));
        gc.setLineWidth(2.6);
        gc.setLineCap(StrokeLineCap.ROUND);

        gc.beginPath();
        for (int i = 0; i < pts; i++) {
            float mag = bands[Math.min(bands.length - 1, i)];
            double sign = (i % 2 == 0) ? -1.0 : 1.0;
            double x = padX + i * step;
            double y = midY + sign * mag * amp;
            if (i == 0) {
                gc.moveTo(x, y);
            } else {
                gc.lineTo(x, y);
            }
        }
        gc.stroke();
    }
}
