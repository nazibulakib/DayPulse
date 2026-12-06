package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Station;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import java.util.Locale;

/**
 * Animated FM-inspired frequency dial strip rendered during station tuning and live playback.
 * Slides smoothly to the newly tuned station position and renders a visual-only shimmer while buffering
 * (never emits synthetic static audio), halting its timer when hidden or under Reduce Motion.
 */
public class TuningDialCanvas extends StackPane {

    private static final double MIN_MHZ = 88.0;
    private static final double MAX_MHZ = 108.0;

    private static final Color TRACK_DARK = Color.rgb(255, 255, 255, 0.14);
    private static final Color TRACK_LIGHT = Color.rgb(27, 34, 51, 0.14);
    private static final Color TEXT_DARK = Color.web("#9AA4B8");
    private static final Color TEXT_LIGHT = Color.web("#556075");
    private static final Color NEEDLE_DARK = Color.web("#F472B6");
    private static final Color NEEDLE_LIGHT = Color.web("#BE185D");
    private static final Color PILL_BG_DARK = Color.rgb(244, 114, 182, 0.22);
    private static final Color PILL_BG_LIGHT = Color.rgb(190, 24, 93, 0.14);
    private static final int SHIMMER_STEPS = 24;
    private static final LinearGradient[] SHIMMER_DARK = buildShimmerCache(NEEDLE_DARK);
    private static final LinearGradient[] SHIMMER_LIGHT = buildShimmerCache(NEEDLE_LIGHT);
    private static final Font DIAL_FONT = Font.font("Inter", 10.5);
    private static final Font PILL_FONT = Font.font("Inter", 10.5);

    private static LinearGradient[] buildShimmerCache(Color needleColor) {
        LinearGradient[] out = new LinearGradient[SHIMMER_STEPS + 1];
        Color peak = Color.color(needleColor.getRed(), needleColor.getGreen(), needleColor.getBlue(), 0.20);
        for (int i = 0; i <= SHIMMER_STEPS; i++) {
            double pos = (i / (double) SHIMMER_STEPS) * 1.4 - 0.2;
            out[i] = new LinearGradient(
                    Math.max(0.0, pos - 0.18), 0,
                    Math.min(1.0, pos + 0.18), 0,
                    true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.TRANSPARENT),
                    new Stop(0.5, peak),
                    new Stop(1.0, Color.TRANSPARENT));
        }
        return out;
    }

    private final Canvas canvas = new Canvas(420, 52);
    private final FrameClock.FrameListener frameListener = this::onFrameTick;

    private double currentMhz = 94.5;
    private double targetMhz = 94.5;
    private boolean buffering = false;
    private boolean reduceMotion = false;
    private ThemeMode themeMode = ThemeMode.DARK;
    private double shimmerPhase = 0.0;
    private boolean activeVisible = false;

    public TuningDialCanvas() {
        setMinSize(0, 52);
        setPrefHeight(52);
        setMaxSize(Double.MAX_VALUE, 52);
        canvas.setManaged(false);
        getChildren().add(canvas);
        widthProperty().addListener((o, ov, nv) -> {
            canvas.setWidth(Math.max(1.0, nv.doubleValue()));
            canvas.setHeight(52);
            draw();
        });
    }

    private void onFrameTick(double dt, long nowNanos) {
        boolean moving = Math.abs(targetMhz - currentMhz) > 0.02;
        if (moving) {
            currentMhz += (targetMhz - currentMhz) * Math.min(1.0, dt * 10.0);
        } else {
            currentMhz = targetMhz;
        }
        if (buffering) {
            shimmerPhase = (shimmerPhase + dt * 1.4) % 1.4;
        }
        draw();
        if (!moving && !buffering) {
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    public void startAnimation() {
        activeVisible = true;
        boolean effReduce = reduceMotion || Motion.isReduceMotion();
        if (!effReduce && (Math.abs(targetMhz - currentMhz) > 0.02 || buffering)) {
            FrameClock.getInstance().register(frameListener);
        }
        draw();
    }

    public void stopAnimation() {
        activeVisible = false;
        FrameClock.getInstance().unregister(frameListener);
    }

    public void updateState(Station station, PlayerState state, boolean reduceMotion, ThemeMode themeMode) {
        boolean effReduce = reduceMotion || Motion.isReduceMotion();
        this.reduceMotion = effReduce;
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
        this.targetMhz = station != null ? station.dialFrequencyMhz() : 94.5;
        this.buffering = state == PlayerState.LOADING || state == PlayerState.BUFFERING;

        if (effReduce) {
            this.currentMhz = this.targetMhz;
            FrameClock.getInstance().unregister(frameListener);
            draw();
            return;
        }
        if (activeVisible && (Math.abs(targetMhz - currentMhz) > 0.02 || buffering)) {
            FrameClock.getInstance().register(frameListener);
        }
        draw();
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 30 || h <= 10) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        boolean dark = themeMode == ThemeMode.DARK;
        Color track = dark ? TRACK_DARK : TRACK_LIGHT;
        Color labelColor = dark ? TEXT_DARK : TEXT_LIGHT;
        Color needleColor = dark ? NEEDLE_DARK : NEEDLE_LIGHT;

        double padX = 14.0;
        double usableW = Math.max(40.0, w - padX * 2);

        if (buffering && !reduceMotion) {
            int bucket = Math.min(SHIMMER_STEPS, Math.max(0, (int) Math.round((shimmerPhase / 1.4) * SHIMMER_STEPS)));
            gc.setFill(dark ? SHIMMER_DARK[bucket] : SHIMMER_LIGHT[bucket]);
            gc.fillRoundRect(0, 2, w, h - 4, 12, 12);
        }

        gc.setStroke(track);
        gc.setFill(labelColor);
        gc.setFont(DIAL_FONT);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.TOP);

        for (int mhz = 88; mhz <= 108; mhz += 2) {
            double x = padX + ((mhz - MIN_MHZ) / (MAX_MHZ - MIN_MHZ)) * usableW;
            boolean major = (mhz % 4 == 0);
            gc.setLineWidth(major ? 1.4 : 1.0);
            gc.strokeLine(x, major ? 21 : 25, x, 33);
            if (major) {
                gc.fillText(String.valueOf(mhz), x, 36);
            }
        }

        double ratio = Math.max(0.0, Math.min(1.0, (currentMhz - MIN_MHZ) / (MAX_MHZ - MIN_MHZ)));
        double nx = padX + ratio * usableW;

        double pillW = 62.0;
        double pillH = 16.0;
        double pillX = Math.max(4.0, Math.min(w - pillW - 4.0, nx - pillW / 2.0));
        gc.setFill(dark ? PILL_BG_DARK : PILL_BG_LIGHT);
        gc.fillRoundRect(pillX, 2.0, pillW, pillH, 999, 999);
        gc.setStroke(needleColor);
        gc.setLineWidth(1.0);
        gc.strokeRoundRect(pillX, 2.0, pillW, pillH, 999, 999);

        gc.setStroke(needleColor);
        gc.setLineWidth(2.2);
        gc.strokeLine(nx, pillH + 2.0, nx, 34);

        gc.setFill(needleColor);
        gc.setFont(PILL_FONT);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(String.format(Locale.ROOT, "%.1f FM", currentMhz), pillX + pillW / 2.0, 2.0 + pillH / 2.0);
    }
}
