package com.daypulse.ui;

import com.daypulse.cook.TimelineScheduler;
import com.daypulse.core.ThemeMode;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Custom JavaFX {@link Canvas} rendering a multi-dish synchronized cooking timeline
 * with color-coded Prep / Active / Passive bars, clickable step inspection, and a live playhead.
 */
public class TimelineCanvas extends Canvas {

    private record HitRect(double x, double y, double w, double h, TimelineScheduler.ScheduledStep step) {
        boolean contains(double px, double py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    private static final double LEFT_MARGIN = 150.0;
    private static final double RIGHT_MARGIN = 26.0;
    private static final double TOP_MARGIN = 34.0;
    private static final double LANE_HEIGHT = 48.0;

    private static final Font FONT_10_5 = Font.font("Inter", 10.5);
    private static final Font FONT_10_5_SEMI = Font.font("Inter", FontWeight.SEMI_BOLD, 10.5);
    private static final Font FONT_11 = Font.font("Inter", 11);
    private static final Font FONT_12_SEMI = Font.font("Inter", FontWeight.SEMI_BOLD, 12);
    private static final Font FONT_13 = Font.font("Inter", 13);

    private static final Color LABEL_DARK = Color.rgb(236, 240, 250, 0.90);
    private static final Color LABEL_LIGHT = Color.rgb(30, 41, 59, 0.90);
    private static final Color MUTED_DARK = Color.rgb(180, 190, 210, 0.65);
    private static final Color MUTED_LIGHT = Color.rgb(71, 85, 105, 0.72);
    private static final Color GRID_DARK = Color.rgb(255, 255, 255, 0.10);
    private static final Color GRID_LIGHT = Color.rgb(15, 23, 42, 0.10);
    private static final Color BUSY_DARK = Color.rgb(251, 113, 133, 0.14);
    private static final Color BUSY_LIGHT = Color.rgb(251, 113, 133, 0.12);
    private static final Color FINISH_MINT = Color.rgb(110, 231, 183, 0.7);
    private static final Color PREP_NORM = Color.web("#F59E0B", 0.78);
    private static final Color PREP_SEL = Color.web("#F59E0B", 0.96);
    private static final Color ACTIVE_NORM = Color.web("#FB7185", 0.78);
    private static final Color ACTIVE_SEL = Color.web("#FB7185", 0.96);
    private static final Color PASSIVE_NORM = Color.web("#14B8A6", 0.78);
    private static final Color PASSIVE_SEL = Color.web("#14B8A6", 0.96);
    private static final Color PLAY_DARK = Color.web("#FBBF24");
    private static final Color PLAY_LIGHT = Color.web("#D97706");

    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private TimelineScheduler.KitchenTimelinePlan plan = TimelineScheduler.buildSynchronizedPlan(List.of());
    private long elapsedSeconds = 0L;
    private ThemeMode themeMode = ThemeMode.DARK;
    private LocalTime plannedStartTime = LocalTime.now();
    private final List<HitRect> hitTargets = new ArrayList<>();
    private TimelineScheduler.ScheduledStep selectedStep;
    private Consumer<TimelineScheduler.ScheduledStep> onStepSelected;

    private static final double DRAW_IN_SECONDS = 0.40;
    private double barReveal = 1.0;
    private double drawInElapsed = 0.0;
    private int lastPlanSignature = -1;
    private boolean animating = false;
    private final FrameClock.FrameListener frameListener = this::onDrawInTick;

    public TimelineCanvas() {
        super(640, 170);
        setOnMouseClicked(this::handleClick);
        widthProperty().addListener((o, ov, nv) -> redraw());
        heightProperty().addListener((o, ov, nv) -> redraw());
        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopLoop();
            }
        });
    }

    public void setOnStepSelected(Consumer<TimelineScheduler.ScheduledStep> handler) {
        this.onStepSelected = handler;
    }

    public void updateState(
            TimelineScheduler.KitchenTimelinePlan plan,
            long elapsedSeconds,
            LocalTime plannedStartTime,
            ThemeMode themeMode) {
        this.plan = plan == null ? TimelineScheduler.buildSynchronizedPlan(List.of()) : plan;
        this.elapsedSeconds = Math.max(0L, elapsedSeconds);
        this.plannedStartTime = plannedStartTime == null ? LocalTime.now() : plannedStartTime;
        this.themeMode = themeMode == null ? ThemeMode.DARK : themeMode;
        double desiredHeight = Math.max(150.0, TOP_MARGIN + Math.max(1, this.plan.lanes().size()) * LANE_HEIGHT + 24.0);
        if (Math.abs(getHeight() - desiredHeight) > 1.0) {
            setHeight(desiredHeight);
        }
        int sig = this.plan.isEmpty() ? 0 : (this.plan.lanes().size() * 31 + this.plan.totalDurationMinutes());
        boolean planChanged = sig != lastPlanSignature;
        lastPlanSignature = sig;
        if (planChanged && !this.plan.isEmpty() && !Motion.isReduceMotion()) {
            barReveal = 0.05;
            drawInElapsed = 0.0;
            startLoop();
        } else if (Motion.isReduceMotion()) {
            stopLoop();
            barReveal = 1.0;
        }
        redraw();
    }

    private void startLoop() {
        if (!animating) {
            animating = true;
            FrameClock.getInstance().register(frameListener);
        }
    }

    private void stopLoop() {
        if (animating) {
            animating = false;
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    private void onDrawInTick(double dt, long nowNanos) {
        drawInElapsed = Math.min(DRAW_IN_SECONDS, drawInElapsed + dt);
        double t = drawInElapsed / DRAW_IN_SECONDS;
        barReveal = 1.0 - Math.pow(1.0 - t, 3);
        redraw();
        if (drawInElapsed >= DRAW_IN_SECONDS) {
            barReveal = 1.0;
            stopLoop();
        }
    }

    public void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 40 || h <= 40) {
            return;
        }
        GraphicsContext gc = getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);
        hitTargets.clear();

        boolean dark = themeMode == ThemeMode.DARK;
        Color labelColor = dark ? LABEL_DARK : LABEL_LIGHT;
        Color mutedColor = dark ? MUTED_DARK : MUTED_LIGHT;
        Color gridColor = dark ? GRID_DARK : GRID_LIGHT;

        if (plan.isEmpty() || plan.totalDurationMinutes() <= 0) {
            gc.setFill(mutedColor);
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.CENTER);
            gc.setFont(FONT_13);
            gc.fillText("Add 1 or more dishes from the header to generate a synchronized timeline.", w / 2.0, h / 2.0);
            return;
        }

        double chartWidth = Math.max(120.0, w - LEFT_MARGIN - RIGHT_MARGIN);
        int totalMins = plan.totalDurationMinutes();
        int stepTick = totalMins <= 20 ? 5 : (totalMins <= 60 ? 10 : 15);

        // Busy overlap backdrop highlights
        Color busyColor = dark ? BUSY_DARK : BUSY_LIGHT;
        for (TimelineScheduler.BusyOverlap busy : plan.busyMoments()) {
            double bx1 = LEFT_MARGIN + (busy.startMinute() / (double) totalMins) * chartWidth;
            double bx2 = LEFT_MARGIN + (busy.endMinute() / (double) totalMins) * chartWidth;
            gc.setFill(busyColor);
            gc.fillRect(bx1, TOP_MARGIN - 6, Math.max(4, bx2 - bx1), h - TOP_MARGIN - 12);
        }

        // Time axis ticks
        gc.setFont(FONT_11);
        gc.setTextBaseline(VPos.BOTTOM);
        gc.setTextAlign(TextAlignment.CENTER);
        for (int m = 0; m <= totalMins; m += stepTick) {
            double tx = LEFT_MARGIN + (m / (double) totalMins) * chartWidth;
            gc.setStroke(gridColor);
            gc.setLineWidth(1.0);
            gc.strokeLine(tx, TOP_MARGIN - 6, tx, h - 18);
            gc.setFill(mutedColor);
            String tickText = "+" + m + "m (" + plannedStartTime.plusMinutes(m).format(CLOCK_FMT) + ")";
            gc.fillText(tickText, tx, TOP_MARGIN - 10);
        }

        // Right-edge Finish All Together marker
        double finishX = LEFT_MARGIN + chartWidth;
        gc.setStroke(FINISH_MINT);
        gc.setLineWidth(1.5);
        gc.strokeLine(finishX, TOP_MARGIN - 6, finishX, h - 18);

        // Lanes
        for (int i = 0; i < plan.lanes().size(); i++) {
            TimelineScheduler.TimelineLane lane = plan.lanes().get(i);
            double laneTop = TOP_MARGIN + i * LANE_HEIGHT;
            double barY = laneTop + 10.0;
            double barH = LANE_HEIGHT - 20.0;

            gc.setFill(labelColor);
            gc.setFont(FONT_12_SEMI);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(truncate(lane.dishTitle(), 18), 8, barY + barH / 2.0 - 7);

            gc.setFill(mutedColor);
            gc.setFont(FONT_10_5);
            String startLabel = lane.startOffsetMinutes() == 0
                    ? "Start immediately"
                    : "Start at +" + lane.startOffsetMinutes() + "m";
            gc.fillText(startLabel, 8, barY + barH / 2.0 + 8);

            for (TimelineScheduler.ScheduledStep step : lane.steps()) {
                double sx = LEFT_MARGIN + (step.startMinute() / (double) totalMins) * chartWidth;
                double fullSw = Math.max(8.0, (step.durationMinutes() / (double) totalMins) * chartWidth - 2.0);
                double sw = Math.max(4.0, fullSw * barReveal);
                boolean selected = selectedStep != null
                        && selectedStep.dishId().equals(step.dishId())
                        && selectedStep.stepNumber() == step.stepNumber();
                Color barFill = switch (step.kind()) {
                    case PREP -> selected ? PREP_SEL : PREP_NORM;
                    case ACTIVE -> selected ? ACTIVE_SEL : ACTIVE_NORM;
                    case PASSIVE -> selected ? PASSIVE_SEL : PASSIVE_NORM;
                };

                gc.setFill(barFill);
                gc.fillRoundRect(sx, barY, sw, barH, 10, 10);

                if (selected) {
                    gc.setStroke(Color.WHITE);
                    gc.setLineWidth(1.8);
                    gc.strokeRoundRect(sx, barY, sw, barH, 10, 10);
                }

                if (sw >= 26) {
                    gc.setFill(Color.WHITE);
                    gc.setFont(FONT_10_5_SEMI);
                    gc.setTextAlign(TextAlignment.CENTER);
                    gc.setTextBaseline(VPos.CENTER);
                    gc.fillText(step.stepNumber() == 0 ? "Prep" : "#" + step.stepNumber(),
                            sx + sw / 2.0, barY + barH / 2.0);
                }
                hitTargets.add(new HitRect(sx, barY, sw, barH, step));
            }
        }

        // Playhead vertical cursor
        double maxSecs = totalMins * 60.0;
        double ratio = Math.max(0.0, Math.min(1.0, elapsedSeconds / maxSecs));
        double playX = LEFT_MARGIN + ratio * chartWidth;
        Color playColor = dark ? PLAY_DARK : PLAY_LIGHT;
        gc.setStroke(playColor);
        gc.setLineWidth(2.2);
        gc.strokeLine(playX, TOP_MARGIN - 8, playX, h - 16);
        gc.setFill(playColor);
        gc.fillOval(playX - 4.5, TOP_MARGIN - 12.5, 9, 9);
    }

    private void handleClick(MouseEvent event) {
        double x = event.getX();
        double y = event.getY();
        for (HitRect rect : hitTargets) {
            if (rect.contains(x, y)) {
                selectedStep = rect.step();
                redraw();
                if (onStepSelected != null) {
                    onStepSelected.accept(rect.step());
                }
                return;
            }
        }
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text == null ? "" : text;
        }
        return text.substring(0, max - 1) + "…";
    }
}
