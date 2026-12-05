package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.vitality.FocusPhase;
import javafx.animation.AnimationTimer;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/**
 * Circular Deep Focus countdown ring with gentle breathing halo animation
 * that respects {@code reduceMotion} and pauses when the module is hidden.
 */
public class FocusRingCanvas extends StackPane {

    private final Canvas canvas = new Canvas(216, 216);

    private double progress = 0.0;
    private String timeText = "25:00";
    private FocusPhase phase = FocusPhase.IDLE;
    private boolean running = false;
    private boolean reduceMotion = false;
    private ThemeMode themeMode = ThemeMode.DARK;

    private double breathPhase = 0.0;
    private long lastNanos = 0L;
    private final AnimationTimer timer;

    public FocusRingCanvas() {
        setMinSize(216, 216);
        setPrefSize(216, 216);
        setMaxSize(216, 216);
        getChildren().add(canvas);

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (reduceMotion) {
                    return;
                }
                double dt = lastNanos == 0L ? 0.016 : Math.min(0.05, (now - lastNanos) / 1_000_000_000.0);
                lastNanos = now;
                breathPhase += dt * (running ? 1.55 : 0.85);
                draw();
            }
        };
    }

    public void startAnimation() {
        if (!reduceMotion) {
            lastNanos = 0L;
            timer.start();
        }
        draw();
    }

    public void stopAnimation() {
        timer.stop();
    }

    public void update(
            double progress,
            String timeText,
            FocusPhase phase,
            boolean running,
            boolean reduceMotion,
            ThemeMode themeMode) {
        this.progress = Math.max(0.0, Math.min(1.0, progress));
        this.timeText = timeText;
        this.phase = phase;
        this.running = running;
        this.reduceMotion = reduceMotion;
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
        if (reduceMotion) {
            timer.stop();
        }
        draw();
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        double cx = w / 2.0;
        double cy = h / 2.0;

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        boolean dark = themeMode == ThemeMode.DARK;
        Color ringAccent = phase.isBreak()
                ? (dark ? Color.web("#6EE7B7") : Color.web("#047857"))
                : (dark ? Color.web("#A78BFA") : Color.web("#6D28D9"));
        Color trackColor = dark ? Color.rgb(255, 255, 255, 0.11) : Color.rgb(27, 34, 51, 0.10);
        Color textColor = dark ? Color.web("#E8ECF4") : Color.web("#1B2233");
        Color mutedColor = dark ? Color.web("#9AA4B8") : Color.web("#556075");

        double breath = reduceMotion ? 0.5 : (0.5 + 0.5 * Math.sin(breathPhase));
        double haloRadius = 88.0 + (running && !reduceMotion ? breath * 14.0 : 4.0);
        double haloAlpha = (running ? 0.24 : 0.10) * (reduceMotion ? 0.65 : (0.65 + 0.35 * breath));

        RadialGradient glow = new RadialGradient(
                0, 0, cx, cy, haloRadius, false, javafx.scene.paint.CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.color(ringAccent.getRed(), ringAccent.getGreen(), ringAccent.getBlue(), haloAlpha)),
                new Stop(0.7, Color.color(ringAccent.getRed(), ringAccent.getGreen(), ringAccent.getBlue(), haloAlpha * 0.35)),
                new Stop(1.0, Color.TRANSPARENT));
        gc.setFill(glow);
        gc.fillOval(cx - haloRadius, cy - haloRadius, haloRadius * 2, haloRadius * 2);

        double radius = 78.0;
        double x = cx - radius;
        double y = cy - radius;
        double size = radius * 2.0;

        gc.setStroke(trackColor);
        gc.setLineWidth(9.0);
        gc.strokeOval(x, y, size, size);

        if (progress > 0.001) {
            gc.setStroke(ringAccent);
            gc.setLineWidth(9.0);
            gc.setLineCap(StrokeLineCap.ROUND);
            gc.strokeArc(x, y, size, size, 90.0, -360.0 * progress, ArcType.OPEN);
        }

        gc.setFill(textColor);
        gc.setFont(Font.font("Source Serif 4", 34));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(timeText, cx, cy - 8);

        gc.setFill(mutedColor);
        gc.setFont(Font.font("Inter", 12));
        gc.fillText(phase.getLabel(), cx, cy + 24);
    }
}
