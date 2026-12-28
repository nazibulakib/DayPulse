package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import com.daypulse.abstracts.Visualizer;

/**
 * Circular radial-spoke visualizer framing the central album art card.
 */
public class CircularVisualizer extends Visualizer {

    private static final int SPOKES = 48;
    private static final Color SECONDARY_DARK = Color.web("#A78BFA");
    private static final Color SECONDARY_LIGHT = Color.web("#B45309");

    private final Color[] spokePalette = new Color[SPOKES];
    private final double[] cosLut = precomputeTrig(true);
    private final double[] sinLut = precomputeTrig(false);
    private Color cachedAccent;
    private ThemeMode cachedTheme;

    private static double[] precomputeTrig(boolean cos) {
        double[] out = new double[SPOKES];
        for (int i = 0; i < SPOKES; i++) {
            double angle = (i / (double) SPOKES) * Math.PI * 2.0 - Math.PI / 2.0;
            out[i] = cos ? Math.cos(angle) : Math.sin(angle);
        }
        return out;
    }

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

        if (cachedTheme != themeMode || !accent.equals(cachedAccent)) {
            Color secondary = themeMode == ThemeMode.DARK ? SECONDARY_DARK : SECONDARY_LIGHT;
            for (int i = 0; i < SPOKES; i++) {
                spokePalette[i] = accent.interpolate(secondary, i / (double) SPOKES);
            }
            cachedAccent = accent;
            cachedTheme = themeMode;
        }
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineWidth(3.0);

        int usableBins = Math.min(bands.length, 44);
        for (int i = 0; i < SPOKES; i++) {
            float mag = bands[(i * usableBins) / SPOKES];
            double len = 4.0 + mag * maxLen;
            double cosA = cosLut[i];
            double sinA = sinLut[i];
            gc.setStroke(spokePalette[i]);
            gc.strokeLine(
                    cx + cosA * baseR,
                    cy + sinA * baseR,
                    cx + cosA * (baseR + len),
                    cy + sinA * (baseR + len));
        }
    }
}
