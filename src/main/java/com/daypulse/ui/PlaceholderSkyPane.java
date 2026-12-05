package com.daypulse.ui;

import com.daypulse.core.DemoOverrides;
import com.daypulse.core.ThemeMode;
import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;

/**
 * Full-bleed Phase 0/1 placeholder sky gradient backdrop.
 * Renders a calm dawn/twilight atmospheric gradient with subtle soft horizon glow,
 * adapts to Dark/Light themes and Dev/Demo overrides, and dims slightly off Morning Pulse.
 * Extended to the full astronomical Living Sky Canvas in Phase 2.
 */
public class PlaceholderSkyPane extends StackPane {

    private final Canvas canvas = new Canvas();
    private ThemeMode themeMode = ThemeMode.DARK;
    private DemoOverrides demoOverrides = DemoOverrides.none();
    private boolean calmMode = false;
    private boolean reduceMotion = false;
    private double phase = 0.0;
    private long lastFrameNanos = 0L;
    private final AnimationTimer timer;

    public PlaceholderSkyPane() {
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());

        widthProperty().addListener((obs, o, n) -> render());
        heightProperty().addListener((obs, o, n) -> render());

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (reduceMotion) {
                    return;
                }
                // Cap off-home ambient drift to ~30 FPS to conserve CPU/GPU.
                long minIntervalNanos = calmMode ? 33_333_333L : 16_666_666L;
                if (lastFrameNanos != 0 && (now - lastFrameNanos) < minIntervalNanos) {
                    return;
                }
                double dt = lastFrameNanos == 0 ? 0.016 : (now - lastFrameNanos) / 1_000_000_000.0;
                lastFrameNanos = now;
                phase += dt * 0.12;
                render();
            }
        };
    }

    public void start() {
        if (!reduceMotion) {
            lastFrameNanos = 0L;
            timer.start();
        }
        render();
    }

    public void stop() {
        timer.stop();
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode;
        render();
    }

    public void setDemoOverrides(DemoOverrides demoOverrides) {
        this.demoOverrides = demoOverrides != null ? demoOverrides : DemoOverrides.none();
        render();
    }

    public void setCalmMode(boolean calmMode) {
        this.calmMode = calmMode;
        render();
    }

    public void setReduceMotion(boolean reduceMotion) {
        this.reduceMotion = reduceMotion;
        if (reduceMotion) {
            timer.stop();
        } else {
            lastFrameNanos = 0L;
            timer.start();
        }
        render();
    }

    private void render() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        if (themeMode == ThemeMode.DARK) {
            LinearGradient sky = new LinearGradient(
                    0, 0, 0.25, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.web("#070B18")),
                    new Stop(0.48, Color.web("#101935")),
                    new Stop(0.82, Color.web("#1C2545")),
                    new Stop(1.0, Color.web("#2B233D"))
            );
            gc.setFill(sky);
            gc.fillRect(0, 0, w, h);

            double glowX = w * (0.74 + Math.sin(phase) * 0.03);
            double glowY = h * (0.28 + Math.cos(phase * 0.7) * 0.02);
            double glowAlpha = calmMode ? 0.13 : 0.24;
            RadialGradient sunGlow = new RadialGradient(
                    0, 0, glowX, glowY, Math.max(w, h) * 0.55, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(255, 184, 107, glowAlpha)),
                    new Stop(0.45, Color.rgb(124, 196, 255, glowAlpha * 0.45)),
                    new Stop(1.0, Color.TRANSPARENT)
            );
            gc.setFill(sunGlow);
            gc.fillRect(0, 0, w, h);
        } else {
            LinearGradient sky = new LinearGradient(
                    0, 0, 0.2, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.web("#E6EEF8")),
                    new Stop(0.50, Color.web("#F2EFE8")),
                    new Stop(1.0, Color.web("#F9EFE0"))
            );
            gc.setFill(sky);
            gc.fillRect(0, 0, w, h);

            double glowX = w * (0.72 + Math.sin(phase) * 0.03);
            double glowY = h * (0.24 + Math.cos(phase * 0.7) * 0.02);
            double glowAlpha = calmMode ? 0.16 : 0.28;
            RadialGradient morningGlow = new RadialGradient(
                    0, 0, glowX, glowY, Math.max(w, h) * 0.5, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(255, 194, 122, glowAlpha)),
                    new Stop(0.55, Color.rgb(124, 196, 255, glowAlpha * 0.35)),
                    new Stop(1.0, Color.TRANSPARENT)
            );
            gc.setFill(morningGlow);
            gc.fillRect(0, 0, w, h);
        }

        if (demoOverrides.aqiOverride() == DemoOverrides.AqiOverride.UNHEALTHY) {
            gc.setFill(Color.rgb(255, 168, 76, calmMode ? 0.08 : 0.16));
            gc.fillRect(0, 0, w, h);
        }

        if (demoOverrides.timeOfDay() == DemoOverrides.TimeOfDayOverride.GOLDEN_HOUR
                || demoOverrides.timeOfDay() == DemoOverrides.TimeOfDayOverride.DAWN) {
            gc.setFill(Color.rgb(255, 166, 98, calmMode ? 0.06 : 0.14));
            gc.fillRect(0, 0, w, h);
        } else if (demoOverrides.timeOfDay() == DemoOverrides.TimeOfDayOverride.NIGHT) {
            gc.setFill(Color.rgb(6, 10, 24, calmMode ? 0.25 : 0.35));
            gc.fillRect(0, 0, w, h);
        }

        if (calmMode) {
            Color veil = themeMode == ThemeMode.DARK
                    ? Color.rgb(11, 16, 32, 0.28)
                    : Color.rgb(247, 244, 238, 0.26);
            gc.setFill(veil);
            gc.fillRect(0, 0, w, h);
        }
    }
}
