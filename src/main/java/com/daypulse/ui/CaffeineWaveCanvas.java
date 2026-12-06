package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.util.TimeUtil;
import com.daypulse.vitality.CaffeineModel;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;

/**
 * Interactive 24-hour caffeine pharmacokinetics wave Canvas.
 * Renders the active caffeine curve, optional dashed "If I have another" ghost curve,
 * city daylight band (sunrise to sunset), sleep threshold line, now marker, and bedtime marker.
 */
public class CaffeineWaveCanvas extends Pane {

    private final Canvas canvas = new Canvas();
    private final DoubleProperty reveal = new SimpleDoubleProperty(1.0);

    private List<CaffeineModel.CurvePoint> points = List.of();
    private LocalDateTime dayStart = LocalDate.now().atStartOfDay();
    private LocalDateTime nowTime = LocalDateTime.now();
    private LocalDateTime bedtime = LocalDate.now().atTime(23, 0);
    private LocalTime sunrise = LocalTime.of(6, 0);
    private LocalTime sunset = LocalTime.of(18, 0);
    private double sleepThresholdMg = CaffeineModel.DEFAULT_SLEEP_THRESHOLD_MG;
    private boolean showWhatIf = false;
    private boolean use24Hour = false;
    private ThemeMode themeMode = ThemeMode.DARK;
    private int hoveredIndex = -1;
    private Timeline revealTimeline;

    public CaffeineWaveCanvas() {
        setMinSize(0, 180);
        setPrefHeight(195);
        canvas.setManaged(false);
        getChildren().add(canvas);
        reveal.addListener((o, ov, nv) -> draw());

        setOnMouseMoved(e -> updateHover(e.getX()));
        setOnMouseExited(e -> {
            hoveredIndex = -1;
            draw();
        });
    }

    @Override
    protected void layoutChildren() {
        double w = Math.max(1.0, getWidth());
        double h = Math.max(1.0, getHeight());
        canvas.setWidth(w);
        canvas.setHeight(h);
        canvas.relocate(0, 0);
        draw();
    }

    public void setWaveData(
            List<CaffeineModel.CurvePoint> points,
            LocalDateTime dayStart,
            LocalDateTime nowTime,
            LocalDateTime bedtime,
            LocalTime sunrise,
            LocalTime sunset,
            double sleepThresholdMg,
            boolean showWhatIf,
            boolean use24Hour,
            ThemeMode themeMode,
            boolean animate,
            boolean reduceMotion) {
        this.points = points != null ? points : List.of();
        this.dayStart = dayStart;
        this.nowTime = nowTime;
        this.bedtime = bedtime;
        this.sunrise = sunrise != null ? sunrise : LocalTime.of(6, 0);
        this.sunset = sunset != null ? sunset : LocalTime.of(18, 0);
        this.sleepThresholdMg = sleepThresholdMg;
        this.showWhatIf = showWhatIf;
        this.use24Hour = use24Hour;
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;

        if (animate && !reduceMotion) {
            playReveal();
        } else {
            reveal.set(1.0);
            draw();
        }
    }

    private void playReveal() {
        if (revealTimeline != null) {
            revealTimeline.stop();
        }
        reveal.set(0.0);
        revealTimeline = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(reveal, 0.0)),
                new KeyFrame(MotionTokens.SLOW, new KeyValue(reveal, 1.0, MotionTokens.EASE_OUT)));
        revealTimeline.play();
    }

    private void updateHover(double mouseX) {
        if (points.isEmpty() || getWidth() <= 60) {
            return;
        }
        double left = 44.0;
        double right = getWidth() - 18.0;
        double norm = Math.max(0.0, Math.min(1.0, (mouseX - left) / Math.max(1.0, right - left)));
        int idx = (int) Math.round(norm * (points.size() - 1));
        if (idx != hoveredIndex) {
            hoveredIndex = idx;
            draw();
        }
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 40 || h <= 40) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        boolean dark = themeMode == ThemeMode.DARK;
        Color textColor = dark ? Color.web("#E8ECF4") : Color.web("#1B2233");
        Color mutedColor = dark ? Color.web("#9AA4B8") : Color.web("#556075");
        Color gridColor = dark ? Color.rgb(255, 255, 255, 0.08) : Color.rgb(27, 34, 51, 0.08);
        Color curveColor = dark ? Color.web("#A78BFA") : Color.web("#6D28D9");
        Color ghostColor = dark ? Color.web("#FFB86B") : Color.web("#B45309");
        Color thresholdColor = dark ? Color.rgb(255, 122, 122, 0.72) : Color.rgb(185, 28, 28, 0.65);

        double padLeft = 44.0;
        double padRight = 18.0;
        double padTop = 28.0;
        double padBottom = 30.0;
        double plotW = w - padLeft - padRight;
        double plotH = h - padTop - padBottom;

        double totalHours = points.size() > 1
                ? java.time.Duration.between(points.get(0).time(), points.get(points.size() - 1).time()).toMinutes() / 60.0
                : 24.0;
        totalHours = Math.max(24.0, totalHours);

        // Shaded daylight band from sunrise to sunset
        double srHours = sunrise.toSecondOfDay() / 3600.0;
        double ssHours = sunset.toSecondOfDay() / 3600.0;
        double dx1 = padLeft + (srHours / totalHours) * plotW;
        double dx2 = padLeft + (ssHours / totalHours) * plotW;
        if (dx2 > dx1) {
            gc.setFill(dark ? Color.rgb(255, 210, 130, 0.07) : Color.rgb(255, 194, 102, 0.16));
            gc.fillRect(dx1, padTop, dx2 - dx1, plotH);
            gc.setFont(Font.font("Inter", 10));
            gc.setFill(mutedColor);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setTextBaseline(VPos.TOP);
            gc.fillText("Daylight", dx1 + 6, padTop + 6);
        }

        double peakData = points.stream()
                .mapToDouble(p -> showWhatIf ? Math.max(p.baseMg(), p.withWhatIfMg()) : p.baseMg())
                .max()
                .orElse(100.0);
        double maxY = Math.max(120.0, Math.ceil(Math.max(peakData, sleepThresholdMg * 1.4) / 50.0) * 50.0);

        // Horizontal grid & Y labels
        gc.setFont(Font.font("Inter", 11));
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.CENTER);
        for (int g = 0; g <= 2; g++) {
            double gy = padTop + (plotH * g / 2.0);
            gc.setStroke(gridColor);
            gc.setLineWidth(1.0);
            gc.strokeLine(padLeft, gy, w - padRight, gy);
            double labelVal = maxY * (1.0 - g / 2.0);
            gc.setFill(mutedColor);
            gc.fillText(Math.round(labelVal) + "", padLeft - 6, gy);
        }

        // Sleep threshold horizontal line
        double threshY = padTop + plotH * (1.0 - Math.min(1.0, sleepThresholdMg / maxY));
        gc.save();
        gc.setStroke(thresholdColor);
        gc.setLineWidth(1.3);
        gc.setLineDashes(5, 4);
        gc.strokeLine(padLeft, threshY, w - padRight, threshY);
        gc.restore();
        gc.setFont(Font.font("Inter", 10));
        gc.setFill(thresholdColor);
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.BOTTOM);
        gc.fillText(Math.round(sleepThresholdMg) + " mg sleep limit", w - padRight - 4, threshY - 3);

        // Curves
        if (!points.isEmpty()) {
            int n = points.size();
            int drawCount = Math.max(2, (int) Math.ceil(n * reveal.get()));
            double[] xs = new double[n];
            double[] ysBase = new double[n];
            double[] ysWhatIf = new double[n];

            for (int i = 0; i < n; i++) {
                double hours = java.time.Duration.between(dayStart, points.get(i).time()).toMinutes() / 60.0;
                xs[i] = padLeft + (hours / totalHours) * plotW;
                ysBase[i] = padTop + plotH * (1.0 - Math.min(1.0, points.get(i).baseMg() / maxY));
                ysWhatIf[i] = padTop + plotH * (1.0 - Math.min(1.0, points.get(i).withWhatIfMg() / maxY));
            }

            // Ghost "If I have another" dashed curve
            if (showWhatIf) {
                gc.save();
                gc.setStroke(ghostColor);
                gc.setLineWidth(2.0);
                gc.setLineDashes(6, 5);
                gc.beginPath();
                gc.moveTo(xs[0], ysWhatIf[0]);
                for (int i = 1; i < Math.min(n, drawCount); i++) {
                    gc.lineTo(xs[i], ysWhatIf[i]);
                }
                gc.stroke();
                gc.restore();
            }

            // Base curve gradient fill + stroke
            int endIdx = Math.min(n, drawCount);
            gc.save();
            gc.beginPath();
            gc.moveTo(xs[0], padTop + plotH);
            for (int i = 0; i < endIdx; i++) {
                gc.lineTo(xs[i], ysBase[i]);
            }
            gc.lineTo(xs[endIdx - 1], padTop + plotH);
            gc.closePath();
            gc.setFill(new LinearGradient(
                    0, padTop, 0, padTop + plotH, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.color(curveColor.getRed(), curveColor.getGreen(), curveColor.getBlue(), 0.28)),
                    new Stop(1.0, Color.TRANSPARENT)));
            gc.fill();
            gc.restore();

            gc.setStroke(curveColor);
            gc.setLineWidth(2.5);
            gc.beginPath();
            gc.moveTo(xs[0], ysBase[0]);
            for (int i = 1; i < endIdx; i++) {
                gc.lineTo(xs[i], ysBase[i]);
            }
            gc.stroke();

            // Hover inspection
            if (hoveredIndex >= 0 && hoveredIndex < n) {
                CaffeineModel.CurvePoint hp = points.get(hoveredIndex);
                double hx = xs[hoveredIndex];
                gc.setStroke(dark ? Color.rgb(255, 255, 255, 0.32) : Color.rgb(27, 34, 51, 0.28));
                gc.setLineWidth(1.0);
                gc.strokeLine(hx, padTop, hx, padTop + plotH);

                String msg = showWhatIf
                        ? String.format(Locale.ROOT, "%s  •  Now %.0f mg  →  With drink %.0f mg",
                        TimeUtil.formatTime(hp.time().toLocalTime(), use24Hour), hp.baseMg(), hp.withWhatIfMg())
                        : String.format(Locale.ROOT, "%s  •  %.0f mg",
                        TimeUtil.formatTime(hp.time().toLocalTime(), use24Hour), hp.baseMg());
                double pillW = showWhatIf ? 275 : 145;
                double px = Math.max(padLeft, Math.min(w - padRight - pillW, hx - pillW / 2.0));
                gc.setFill(dark ? Color.rgb(15, 22, 42, 0.92) : Color.rgb(255, 253, 248, 0.95));
                gc.fillRoundRect(px, 2, pillW, 20, 10, 10);
                gc.setFill(textColor);
                gc.setFont(Font.font("Inter", 11));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.setTextBaseline(VPos.CENTER);
                gc.fillText(msg, px + pillW / 2.0, 12);
            }
        }

        // Now marker
        double nowHours = java.time.Duration.between(dayStart, nowTime).toMinutes() / 60.0;
        if (nowHours >= 0.0 && nowHours <= totalHours) {
            double nx = padLeft + (nowHours / totalHours) * plotW;
            Color nowColor = dark ? Color.web("#6EE7B7") : Color.web("#047857");
            gc.setStroke(nowColor);
            gc.setLineWidth(1.5);
            gc.strokeLine(nx, padTop, nx, padTop + plotH);
            gc.setFill(nowColor);
            gc.setFont(Font.font("Inter", 10));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.BOTTOM);
            gc.fillText("Now", nx, padTop - 3);
        }

        // Bedtime marker
        double bedHours = java.time.Duration.between(dayStart, bedtime).toMinutes() / 60.0;
        if (bedHours >= 0.0 && bedHours <= totalHours) {
            double bx = padLeft + (bedHours / totalHours) * plotW;
            gc.save();
            gc.setStroke(ghostColor);
            gc.setLineWidth(1.5);
            gc.setLineDashes(4, 3);
            gc.strokeLine(bx, padTop, bx, padTop + plotH);
            gc.restore();
            gc.setFill(ghostColor);
            gc.setFont(Font.font("Inter", 10));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.BOTTOM);
            gc.fillText("Bed", bx, padTop - 3);
        }

        // X axis ticks
        gc.setFont(Font.font("Inter", 11));
        gc.setFill(mutedColor);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.TOP);
        for (int hour = 0; hour <= (int) totalHours; hour += 4) {
            double tx = padLeft + (hour / totalHours) * plotW;
            LocalTime lt = dayStart.plusHours(hour).toLocalTime();
            String label = use24Hour
                    ? String.format("%02d:00", lt.getHour())
                    : (lt.getHour() == 0 ? "12a" : (lt.getHour() < 12 ? lt.getHour() + "a"
                    : (lt.getHour() == 12 ? "12p" : (lt.getHour() - 12) + "p")));
            gc.fillText(label, tx, padTop + plotH + 8);
        }
    }
}
