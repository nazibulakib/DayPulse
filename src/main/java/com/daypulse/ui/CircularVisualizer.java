package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;

/**
 * Circular radial-spoke visualizer framing the central album art card.
 */
public class CircularVisualizer extends Visualizer {

    public CircularVisualizer() {
        super("Circular");
    }

    @Override
    protected void drawFrame(
            GraphicsContext gc,
            double width,
            double height,
            float[] bands,
            ThemeMode themeMode,
            Color accent) {
        double cx = width / 2.0;
        double cy = height / 2.0;
        double baseR = Math.min(width, height) * 0.34;
        double maxLen = Math.min(width, height) * 0.14;
        int spokes = 48;

        Color secondary = themeMode == ThemeMode.DARK ? Color.web("#A78BFA") : Color.web("#6D28D9");
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineWidth(3.0);

        for (int i = 0; i < spokes; i++) {
            float mag = bands[(i * bands.length) / spokes];
            double angle = (i / (double) spokes) * Math.PI * 2.0 - Math.PI / 2.0;
            double len = 4.0 + mag * maxLen;
            double x1 = cx + Math.cos(angle) * baseR;
            double y1 = cy + Math.sin(angle) * baseR;
            double x2 = cx + Math.cos(angle) * (baseR + len);
            double y2 = cy + Math.sin(angle) * (baseR + len);
            gc.setStroke(accent.interpolate(secondary, i / (double) spokes));
            gc.strokeLine(x1, y1, x2, y2);
        }
    }
}
