package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.util.TimeUtil;
import com.daypulse.vitality.CaffeineModel;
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

    private static final double REVEAL_SECONDS = 0.45;
    private static final double MORPH_SECONDS = 0.30;
    private static final Font FONT_10 = Font.font("Inter", 10);
    private static final Font FONT_11 = Font.font("Inter", 11);

    private static final Color TEXT_DARK = Color.web("#E8ECF4");
    private static final Color TEXT_LIGHT = Color.web("#1B2233");
    private static final Color MUTED_DARK = Color.web("#9AA4B8");
    private static final Color MUTED_LIGHT = Color.web("#556075");
    private static final Color GRID_DARK = Color.rgb(255, 255, 255, 0.08);
    private static final Color GRID_LIGHT = Color.rgb(27, 34, 51, 0.08);
    private static final Color CURVE_DARK = Color.web("#A78BFA");
    private static final Color CURVE_LIGHT = Color.web("#6D28D9");
    private static final Color GHOST_DARK = Color.web("#FFB86B");
    private static final Color GHOST_LIGHT = Color.web("#B45309");
    private static final Color THRESH_DARK = Color.rgb(255, 122, 122, 0.72);
    private static final Color THRESH_LIGHT = Color.rgb(185, 28, 28, 0.65);
    private static final Color DAY_BAND_DARK = Color.rgb(255, 210, 130, 0.07);
    private static final Color DAY_BAND_LIGHT = Color.rgb(255, 194, 102, 0.16);
    private static final Color NOW_DARK = Color.web("#6EE7B7");
    private static final Color NOW_LIGHT = Color.web("#047857");
    private static final Color CROSSHAIR_DARK = Color.rgb(255, 255, 255, 0.32);
    private static final Color CROSSHAIR_LIGHT = Color.rgb(27, 34, 51, 0.28);
    private static final Color PILL_DARK = Color.rgb(15, 22, 42, 0.92);
    private static final Color PILL_LIGHT = Color.rgb(255, 253, 248, 0.95);

    private LinearGradient cachedCurveFill;
    private ThemeMode cachedFillTheme;
    private double cachedFillTop = -1.0;
    private double cachedFillHeight = -1.0;

    private final Canvas canvas = new Canvas();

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

    private double[] startBaseMgs = new double[0];
    private double[] currentBaseMgs = new double[0];
    private double[] targetBaseMgs = new double[0];
    private double[] startWhatIfMgs = new double[0];
    private double[] currentWhatIfMgs = new double[0];
    private double[] targetWhatIfMgs = new double[0];
    private double[] bufXs = new double[0];
    private double[] bufYsBase = new double[0];
    private double[] bufYsWhatIf = new double[0];
    private boolean hasRenderedOnce = false;
    private boolean morphMode = false;
    private double reveal = 1.0;
    private double animElapsed = 0.0;
    private boolean animating = false;
    private final FrameClock.FrameListener frameListener = this::onFrameTick;

    public CaffeineWaveCanvas() {
        setMinSize(0, 180);
        setPrefHeight(195);
        canvas.setManaged(false);
        getChildren().add(canvas);

        setOnMouseMoved(e -> updateHover(e.getX()));
        setOnMouseExited(e -> {
            hoveredIndex = -1;
            draw();
        });
        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopLoop();
            }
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

        int n = this.points.size();
        ensureBuffers(n);
        for (int i = 0; i < n; i++) {
            double nb = this.points.get(i).baseMg();
            double nw = this.points.get(i).withWhatIfMg();
            startBaseMgs[i] = i < currentBaseMgs.length ? currentBaseMgs[i] : nb;
            targetBaseMgs[i] = nb;
            startWhatIfMgs[i] = i < currentWhatIfMgs.length ? currentWhatIfMgs[i] : nw;
            targetWhatIfMgs[i] = nw;
        }

        if (animate && !reduceMotion && !Motion.isReduceMotion() && n > 0) {
            if (hasRenderedOnce && startBaseMgs.length == n) {
                morphMode = true;
                reveal = 1.0;
            } else {
                morphMode = false;
                reveal = 0.0;
                System.arraycopy(targetBaseMgs, 0, currentBaseMgs, 0, n);
                System.arraycopy(targetWhatIfMgs, 0, currentWhatIfMgs, 0, n);
            }
            hasRenderedOnce = true;
            animElapsed = 0.0;
            startLoop();
        } else {
            stopLoop();
            if (n > 0) {
                System.arraycopy(targetBaseMgs, 0, currentBaseMgs, 0, n);
                System.arraycopy(targetWhatIfMgs, 0, currentWhatIfMgs, 0, n);
            }
            hasRenderedOnce = n > 0;
            reveal = 1.0;
            draw();
        }
    }

    private void ensureBuffers(int n) {
        if (targetBaseMgs.length != n) {
            double[] oldB = currentBaseMgs;
            double[] oldW = currentWhatIfMgs;
            startBaseMgs = new double[n];
            currentBaseMgs = new double[n];
            targetBaseMgs = new double[n];
            startWhatIfMgs = new double[n];
            currentWhatIfMgs = new double[n];
            targetWhatIfMgs = new double[n];
            bufXs = new double[n];
            bufYsBase = new double[n];
            bufYsWhatIf = new double[n];
            if (oldB.length == n) {
                System.arraycopy(oldB, 0, currentBaseMgs, 0, n);
                System.arraycopy(oldW, 0, currentWhatIfMgs, 0, n);
            }
        }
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

    private void onFrameTick(double dt, long nowNanos) {
        double dur = morphMode ? MORPH_SECONDS : REVEAL_SECONDS;
        animElapsed = Math.min(dur, animElapsed + dt);
        double t = animElapsed / dur;
        double eased = 1.0 - Math.pow(1.0 - t, 3);
        int n = Math.min(points.size(), targetBaseMgs.length);
        if (morphMode) {
            for (int i = 0; i < n; i++) {
                currentBaseMgs[i] = startBaseMgs[i] + (targetBaseMgs[i] - startBaseMgs[i]) * eased;
                currentWhatIfMgs[i] = startWhatIfMgs[i] + (targetWhatIfMgs[i] - startWhatIfMgs[i]) * eased;
            }
            reveal = 1.0;
        } else {
            reveal = eased;
        }
        draw();
        if (animElapsed >= dur) {
            reveal = 1.0;
            if (n > 0) {
                System.arraycopy(targetBaseMgs, 0, currentBaseMgs, 0, n);
                System.arraycopy(targetWhatIfMgs, 0, currentWhatIfMgs, 0, n);
            }
            stopLoop();
        }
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
        Color textColor = dark ? TEXT_DARK : TEXT_LIGHT;
        Color mutedColor = dark ? MUTED_DARK : MUTED_LIGHT;
        Color gridColor = dark ? GRID_DARK : GRID_LIGHT;
        Color curveColor = dark ? CURVE_DARK : CURVE_LIGHT;
        Color ghostColor = dark ? GHOST_DARK : GHOST_LIGHT;
        Color thresholdColor = dark ? THRESH_DARK : THRESH_LIGHT;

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
            gc.setFill(dark ? DAY_BAND_DARK : DAY_BAND_LIGHT);
            gc.fillRect(dx1, padTop, dx2 - dx1, plotH);
            gc.setFont(FONT_10);
            gc.setFill(mutedColor);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setTextBaseline(VPos.TOP);
            gc.fillText("Daylight", dx1 + 6, padTop + 6);
        }

        double peakData = 0.0;
        for (int i = 0; i < points.size(); i++) {
            CaffeineModel.CurvePoint p = points.get(i);
            double v = showWhatIf ? Math.max(p.baseMg(), p.withWhatIfMg()) : p.baseMg();
            if (v > peakData) {
                peakData = v;
            }
        }
        if (points.isEmpty()) {
            peakData = 100.0;
        }
        double maxY = Math.max(120.0, Math.ceil(Math.max(peakData, sleepThresholdMg * 1.4) / 50.0) * 50.0);

        // Horizontal grid & Y labels
        gc.setFont(FONT_11);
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
        gc.setFont(FONT_10);
        gc.setFill(thresholdColor);
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.BOTTOM);
        gc.fillText(Math.round(sleepThresholdMg) + " mg sleep limit", w - padRight - 4, threshY - 3);

        // Curves
        if (!points.isEmpty()) {
            int n = points.size();
            ensureBuffers(n);
            int drawCount = Math.max(2, (int) Math.ceil(n * reveal));
            double[] xs = bufXs;
            double[] ysBase = bufYsBase;
            double[] ysWhatIf = bufYsWhatIf;

            for (int i = 0; i < n; i++) {
                double hours = java.time.Duration.between(dayStart, points.get(i).time()).toMinutes() / 60.0;
                double baseVal = i < currentBaseMgs.length ? currentBaseMgs[i] : points.get(i).baseMg();
                double whatIfVal = i < currentWhatIfMgs.length ? currentWhatIfMgs[i] : points.get(i).withWhatIfMg();
                xs[i] = padLeft + (hours / totalHours) * plotW;
                ysBase[i] = padTop + plotH * (1.0 - Math.min(1.0, baseVal / maxY));
                ysWhatIf[i] = padTop + plotH * (1.0 - Math.min(1.0, whatIfVal / maxY));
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
            if (cachedCurveFill == null
                    || cachedFillTheme != themeMode
                    || Math.abs(padTop - cachedFillTop) > 0.5
                    || Math.abs(plotH - cachedFillHeight) > 0.5) {
                cachedCurveFill = new LinearGradient(
                        0, padTop, 0, padTop + plotH, false, CycleMethod.NO_CYCLE,
                        new Stop(0.0, Color.color(curveColor.getRed(), curveColor.getGreen(), curveColor.getBlue(), 0.28)),
                        new Stop(1.0, Color.TRANSPARENT));
                cachedFillTheme = themeMode;
                cachedFillTop = padTop;
                cachedFillHeight = plotH;
            }
            gc.save();
            gc.beginPath();
            gc.moveTo(xs[0], padTop + plotH);
            for (int i = 0; i < endIdx; i++) {
                gc.lineTo(xs[i], ysBase[i]);
            }
            gc.lineTo(xs[endIdx - 1], padTop + plotH);
            gc.closePath();
            gc.setFill(cachedCurveFill);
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
                gc.setStroke(dark ? CROSSHAIR_DARK : CROSSHAIR_LIGHT);
                gc.setLineWidth(1.0);
                gc.strokeLine(hx, padTop, hx, padTop + plotH);

                String msg = showWhatIf
                        ? String.format(Locale.ROOT, "%s  •  Now %.0f mg  →  With drink %.0f mg",
                        TimeUtil.formatTime(hp.time().toLocalTime(), use24Hour), hp.baseMg(), hp.withWhatIfMg())
                        : String.format(Locale.ROOT, "%s  •  %.0f mg",
                        TimeUtil.formatTime(hp.time().toLocalTime(), use24Hour), hp.baseMg());
                double pillW = showWhatIf ? 275 : 145;
                double px = Math.max(padLeft, Math.min(w - padRight - pillW, hx - pillW / 2.0));
                gc.setFill(dark ? PILL_DARK : PILL_LIGHT);
                gc.fillRoundRect(px, 2, pillW, 20, 10, 10);
                gc.setFill(textColor);
                gc.setFont(FONT_11);
                gc.setTextAlign(TextAlignment.CENTER);
                gc.setTextBaseline(VPos.CENTER);
                gc.fillText(msg, px + pillW / 2.0, 12);
            }
        }

        // Now marker
        double nowHours = java.time.Duration.between(dayStart, nowTime).toMinutes() / 60.0;
        if (nowHours >= 0.0 && nowHours <= totalHours) {
            double nx = padLeft + (nowHours / totalHours) * plotW;
            Color nowColor = dark ? NOW_DARK : NOW_LIGHT;
            gc.setStroke(nowColor);
            gc.setLineWidth(1.5);
            gc.strokeLine(nx, padTop, nx, padTop + plotH);
            gc.setFill(nowColor);
            gc.setFont(FONT_10);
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
            gc.setFont(FONT_10);
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.BOTTOM);
            gc.fillText("Bed", bx, padTop - 3);
        }

        // X axis ticks
        gc.setFont(FONT_11);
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
