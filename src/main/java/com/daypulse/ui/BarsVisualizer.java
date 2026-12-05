package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;

/**
 * Vertical rounded-bar spectrum visualizer.
 */
public class BarsVisualizer extends Visualizer {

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

        Color secondary = themeMode == ThemeMode.DARK ? Color.web("#7CC4FF") : Color.web("#0369A1");
        LinearGradient fill = new LinearGradient(
                0, baseline - maxH, 0, baseline, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, secondary),
                new Stop(1.0, accent));
        gc.setFill(fill);

        for (int i = 0; i < barCount; i++) {
            float mag = bands[Math.min(bands.length - 1, i * 2)];
            double bh = Math.max(4.0, mag * maxH);
            double x = padX + i * step + (step - barW) * 0.5;
            gc.fillRoundRect(x, baseline - bh, barW, bh, 4, 4);
        }
    }
}
