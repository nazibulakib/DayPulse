package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import com.daypulse.model.FocusPhase;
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

    private static final Color BREAK_DARK = Color.web("#6EE7B7");
    private static final Color BREAK_LIGHT = Color.web("#047857");
    private static final Color FOCUS_DARK = Color.web("#38BDF8");
    private static final Color FOCUS_LIGHT = Color.web("#D97706");
    private static final Color TRACK_DARK = Color.rgb(255, 255, 255, 0.11);
    private static final Color TRACK_LIGHT = Color.rgb(27, 34, 51, 0.10);
    private static final Color TEXT_DARK = Color.web("#E8ECF4");
    private static final Color TEXT_LIGHT = Color.web("#1B2233");
    private static final Color MUTED_DARK = Color.web("#9AA4B8");
    private static final Color MUTED_LIGHT = Color.web("#556075");
    private static final Font TIME_FONT = Font.font("Source Serif 4", 34);
    private static final Font PHASE_FONT = Font.font("Inter", 12);

    private final Canvas canvas = new Canvas(216, 216);

    private double progress = 0.0;
    private String timeText = "25:00";
    private FocusPhase phase = FocusPhase.IDLE;
    private boolean running = false;
    private boolean reduceMotion = false;
    private ThemeMode themeMode = ThemeMode.DARK;

    private static final int HALO_BUCKETS = 20;
    private static final RadialGradient[] BREAK_DARK_HALOS = buildHaloCache(BREAK_DARK);
    private static final RadialGradient[] BREAK_LIGHT_HALOS = buildHaloCache(BREAK_LIGHT);
    private static final RadialGradient[] FOCUS_DARK_HALOS = buildHaloCache(FOCUS_DARK);
    private static final RadialGradient[] FOCUS_LIGHT_HALOS = buildHaloCache(FOCUS_LIGHT);

    private static RadialGradient[] buildHaloCache(Color accent) {
        RadialGradient[] cache = new RadialGradient[HALO_BUCKETS + 1];
        for (int i = 0; i <= HALO_BUCKETS; i++) {
            double alpha = (i / (double) HALO_BUCKETS) * 0.24;
            cache[i] = new RadialGradient(
                    0, 0, 0.5, 0.5, 0.5, true, javafx.scene.paint.CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.color(accent.getRed(), accent.getGreen(), accent.getBlue(), alpha)),
                    new Stop(0.7, Color.color(accent.getRed(), accent.getGreen(), accent.getBlue(), alpha * 0.35)),
                    new Stop(1.0, Color.TRANSPARENT));
        }
        return cache;
    }

    private double breathPhase = 0.0;
    private boolean visibleActive = false;
    private final FrameClock.FrameListener frameListener;

    public FocusRingCanvas() {
        setMinSize(216, 216);
        setPrefSize(216, 216);
        setMaxSize(216, 216);
        getChildren().add(canvas);

        frameListener = (dt, nowNanos) -> {
            if (reduceMotion || Motion.isReduceMotion() || !running) {
                stopLoop();
                return;
            }
            breathPhase += dt * 1.55;
            draw();
        };
    }

    private void stopLoop() {
        FrameClock.getInstance().unregister(frameListener);
    }

    public void startAnimation() {
        visibleActive = true;
        if (!reduceMotion && !Motion.isReduceMotion() && running) {
            FrameClock.getInstance().register(frameListener);
        }
        draw();
    }

    public void stopAnimation() {
        visibleActive = false;
        FrameClock.getInstance().unregister(frameListener);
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
        this.reduceMotion = reduceMotion || Motion.isReduceMotion();
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
        if (this.reduceMotion || !this.running) {
            FrameClock.getInstance().unregister(frameListener);
        } else if (visibleActive) {
            FrameClock.getInstance().register(frameListener);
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
        Color ringAccent;
        RadialGradient[] palette;
        if (phase.isBreak()) {
            ringAccent = dark ? BREAK_DARK : BREAK_LIGHT;
            palette = dark ? BREAK_DARK_HALOS : BREAK_LIGHT_HALOS;
        } else {
            ringAccent = dark ? FOCUS_DARK : FOCUS_LIGHT;
            palette = dark ? FOCUS_DARK_HALOS : FOCUS_LIGHT_HALOS;
        }
        Color trackColor = dark ? TRACK_DARK : TRACK_LIGHT;
        Color textColor = dark ? TEXT_DARK : TEXT_LIGHT;
        Color mutedColor = dark ? MUTED_DARK : MUTED_LIGHT;

        double breath = reduceMotion ? 0.5 : (0.5 + 0.5 * Math.sin(breathPhase));
        double haloRadius = 88.0 + (running && !reduceMotion ? breath * 14.0 : 4.0);
        double haloAlpha = (running ? 0.24 : 0.10) * (reduceMotion ? 0.65 : (0.65 + 0.35 * breath));
        int bucket = Math.min(HALO_BUCKETS, Math.max(0, (int) Math.round((haloAlpha / 0.24) * HALO_BUCKETS)));

        gc.setFill(palette[bucket]);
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
        gc.setFont(TIME_FONT);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(timeText, cx, cy - 8);

        gc.setFill(mutedColor);
        gc.setFont(PHASE_FONT);
        gc.fillText(phase.getLabel(), cx, cy + 24);
    }
}
