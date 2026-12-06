package com.daypulse.ui;

import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemeMode;
import com.daypulse.weather.AqiCategory;
import com.daypulse.weather.HourlyPoint;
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

import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 24-hour weather strip chart Canvas plotting temperature curve,
 * precipitation probability bars, and US AQI band with interactive hover inspection.
 */
public class StripChart extends Pane {

    private static final DateTimeFormatter FMT_24H = DateTimeFormatter.ofPattern("HH");
    private static final DateTimeFormatter FMT_12H = DateTimeFormatter.ofPattern("ha");
    private static final DateTimeFormatter FMT_HOVER_24H = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FMT_HOVER_12H = DateTimeFormatter.ofPattern("h a");
    private static final Font FONT_11 = Font.font("Inter", 11);

    private static final Color TEXT_DARK = Color.web("#E8ECF4");
    private static final Color TEXT_LIGHT = Color.web("#1B2233");
    private static final Color MUTED_DARK = Color.web("#9AA4B8");
    private static final Color MUTED_LIGHT = Color.web("#556075");
    private static final Color GRID_DARK = Color.rgb(255, 255, 255, 0.08);
    private static final Color GRID_LIGHT = Color.rgb(27, 34, 51, 0.08);
    private static final Color TEMP_DARK = Color.web("#FFB86B");
    private static final Color TEMP_LIGHT = Color.web("#C2610C");
    private static final Color RAIN_DARK = Color.rgb(124, 196, 255, 0.38);
    private static final Color RAIN_LIGHT = Color.rgb(3, 105, 161, 0.32);
    private static final Color CROSSHAIR_DARK = Color.rgb(255, 255, 255, 0.35);
    private static final Color CROSSHAIR_LIGHT = Color.rgb(27, 34, 51, 0.28);
    private static final Color PILL_DARK = Color.rgb(15, 22, 42, 0.92);
    private static final Color PILL_LIGHT = Color.rgb(255, 253, 248, 0.95);
    private static final Map<AqiCategory, Color> AQI_COLORS = buildAqiColors();

    private static Map<AqiCategory, Color> buildAqiColors() {
        EnumMap<AqiCategory, Color> map = new EnumMap<>(AqiCategory.class);
        for (AqiCategory cat : AqiCategory.values()) {
            map.put(cat, Color.web(cat.getColorHex(), 0.78));
        }
        return map;
    }

    private LinearGradient cachedTempFill;
    private ThemeMode cachedFillTheme;
    private double cachedFillTop = -1.0;
    private double cachedFillBottom = -1.0;

    private static final double REVEAL_SECONDS = 0.45;
    private static final double MORPH_SECONDS = 0.32;

    private final Canvas canvas = new Canvas();

    private List<HourlyPoint> points = List.of();
    private TemperatureUnit unit = TemperatureUnit.CELSIUS;
    private boolean use24Hour = false;
    private ThemeMode themeMode = ThemeMode.DARK;
    private int hoveredIndex = -1;

    private double[] startTemps = new double[0];
    private double[] currentTemps = new double[0];
    private double[] targetTemps = new double[0];
    private double[] startRains = new double[0];
    private double[] currentRains = new double[0];
    private double[] targetRains = new double[0];
    private double[] bufXs = new double[0];
    private double[] bufYs = new double[0];
    private boolean hasRenderedData = false;
    private boolean morphMode = false;
    private double revealProgress = 1.0;
    private double animElapsed = 0.0;
    private boolean animating = false;
    private final FrameClock.FrameListener frameListener = this::onFrameTick;

    public StripChart() {
        setMinSize(0, 150);
        setPrefHeight(162);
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

    public void setData(
            List<HourlyPoint> points,
            TemperatureUnit unit,
            boolean use24Hour,
            ThemeMode themeMode,
            boolean reduceMotion) {
        this.points = points != null ? points : List.of();
        this.unit = unit != null ? unit : TemperatureUnit.CELSIUS;
        this.use24Hour = use24Hour;
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
        playReveal(reduceMotion);
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
        draw();
    }

    private void playReveal(boolean reduceMotion) {
        int n = points.size();
        if (n == 0) {
            stopLoop();
            draw();
            return;
        }
        ensureBuffers(n);
        for (int i = 0; i < n; i++) {
            double nextTemp = unit.formatValue(points.get(i).temperatureCelsius());
            double nextRain = points.get(i).precipitationProbability();
            startTemps[i] = i < currentTemps.length ? currentTemps[i] : nextTemp;
            targetTemps[i] = nextTemp;
            startRains[i] = i < currentRains.length ? currentRains[i] : nextRain;
            targetRains[i] = nextRain;
        }

        if (reduceMotion || Motion.isReduceMotion()) {
            stopLoop();
            System.arraycopy(targetTemps, 0, currentTemps, 0, n);
            System.arraycopy(targetRains, 0, currentRains, 0, n);
            revealProgress = 1.0;
            hasRenderedData = true;
            draw();
            return;
        }

        if (hasRenderedData && startTemps.length == n) {
            morphMode = true;
            revealProgress = 1.0;
        } else {
            morphMode = false;
            revealProgress = 0.0;
            System.arraycopy(targetTemps, 0, currentTemps, 0, n);
            System.arraycopy(targetRains, 0, currentRains, 0, n);
        }
        hasRenderedData = true;
        animElapsed = 0.0;
        startLoop();
    }

    private void ensureBuffers(int n) {
        if (targetTemps.length != n) {
            double[] oldCurT = currentTemps;
            double[] oldCurR = currentRains;
            startTemps = new double[n];
            currentTemps = new double[n];
            targetTemps = new double[n];
            startRains = new double[n];
            currentRains = new double[n];
            targetRains = new double[n];
            bufXs = new double[n];
            bufYs = new double[n];
            if (oldCurT.length == n) {
                System.arraycopy(oldCurT, 0, currentTemps, 0, n);
                System.arraycopy(oldCurR, 0, currentRains, 0, n);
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
        int n = Math.min(points.size(), targetTemps.length);
        if (morphMode) {
            for (int i = 0; i < n; i++) {
                currentTemps[i] = startTemps[i] + (targetTemps[i] - startTemps[i]) * eased;
                currentRains[i] = startRains[i] + (targetRains[i] - startRains[i]) * eased;
            }
            revealProgress = 1.0;
        } else {
            revealProgress = eased;
        }
        draw();
        if (animElapsed >= dur) {
            revealProgress = 1.0;
            if (n > 0) {
                System.arraycopy(targetTemps, 0, currentTemps, 0, n);
                System.arraycopy(targetRains, 0, currentRains, 0, n);
            }
            stopLoop();
        }
    }

    private void updateHover(double mouseX) {
        if (points.isEmpty() || getWidth() <= 0) {
            return;
        }
        double left = 36.0;
        double right = getWidth() - 18.0;
        double plotW = Math.max(1.0, right - left);
        double norm = (mouseX - left) / plotW;
        int idx = (int) Math.round(norm * (points.size() - 1));
        int clamped = Math.max(0, Math.min(points.size() - 1, idx));
        if (clamped != hoveredIndex) {
            hoveredIndex = clamped;
            draw();
        }
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 20 || h <= 20) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        if (points.isEmpty()) {
            return;
        }

        boolean dark = themeMode == ThemeMode.DARK;
        Color textColor = dark ? TEXT_DARK : TEXT_LIGHT;
        Color mutedColor = dark ? MUTED_DARK : MUTED_LIGHT;
        Color gridColor = dark ? GRID_DARK : GRID_LIGHT;
        Color tempColor = dark ? TEMP_DARK : TEMP_LIGHT;
        Color rainColor = dark ? RAIN_DARK : RAIN_LIGHT;

        double padLeft = 36.0;
        double padRight = 18.0;
        double padTop = 26.0;
        double aqiBarY = h - 34.0;
        double plotBottom = aqiBarY - 8.0;
        double plotW = w - padLeft - padRight;
        double plotH = plotBottom - padTop;

        double minT = Double.POSITIVE_INFINITY;
        double maxT = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < points.size(); i++) {
            double v = unit.formatValue(points.get(i).temperatureCelsius());
            if (v < minT) minT = v;
            if (v > maxT) maxT = v;
        }
        if (minT == Double.POSITIVE_INFINITY) {
            minT = 15.0;
            maxT = 30.0;
        }
        if (Math.abs(maxT - minT) < 2.0) {
            minT -= 1.0;
            maxT += 1.0;
        }
        double rangeT = maxT - minT;

        gc.setStroke(gridColor);
        gc.setLineWidth(1.0);
        for (int g = 0; g <= 2; g++) {
            double gy = padTop + (plotH * g / 2.0);
            gc.strokeLine(padLeft, gy, w - padRight, gy);
        }

        gc.setFont(FONT_11);
        gc.setFill(mutedColor);
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(Math.round(maxT) + "°", padLeft - 6, padTop + 4);
        gc.fillText(Math.round(minT) + "°", padLeft - 6, plotBottom - 4);

        int n = points.size();
        ensureBuffers(n);
        double stepX = n > 1 ? plotW / (n - 1) : plotW;
        double progress = revealProgress;

        // Rain probability bars
        double barW = Math.max(4.0, stepX * 0.48);
        gc.setFill(rainColor);
        for (int i = 0; i < n; i++) {
            double rainPct = i < currentRains.length ? currentRains[i] : points.get(i).precipitationProbability();
            if (rainPct <= 0.1) {
                continue;
            }
            double barH = (rainPct / 100.0) * (plotH * 0.55) * progress;
            double bx = padLeft + i * stepX - barW / 2.0;
            gc.fillRoundRect(bx, plotBottom - barH, barW, barH, 4, 4);
        }

        // AQI band strip
        for (int i = 0; i < n; i++) {
            HourlyPoint p = points.get(i);
            AqiCategory cat = AqiCategory.fromUsAqi(p.usAqi());
            gc.setFill(AQI_COLORS.getOrDefault(cat, TEMP_DARK));
            double bx = padLeft + i * stepX - (stepX * 0.42);
            double bw = Math.max(4.0, stepX * 0.84);
            gc.fillRoundRect(bx, aqiBarY, bw, 7, 3, 3);
        }

        // Temperature gradient fill + line
        double[] xs = bufXs;
        double[] ys = bufYs;
        for (int i = 0; i < n; i++) {
            double val = i < currentTemps.length ? currentTemps[i] : unit.formatValue(points.get(i).temperatureCelsius());
            double norm = (val - minT) / rangeT;
            xs[i] = padLeft + i * stepX;
            ys[i] = plotBottom - (norm * (plotH * 0.84) + plotH * 0.08);
        }

        int drawCount = Math.max(1, (int) Math.ceil(n * progress));
        if (drawCount >= 2) {
            if (cachedTempFill == null
                    || cachedFillTheme != themeMode
                    || Math.abs(padTop - cachedFillTop) > 0.5
                    || Math.abs(plotBottom - cachedFillBottom) > 0.5) {
                cachedTempFill = new LinearGradient(
                        0, padTop, 0, plotBottom, false, CycleMethod.NO_CYCLE,
                        new Stop(0.0, Color.color(tempColor.getRed(), tempColor.getGreen(), tempColor.getBlue(), 0.24)),
                        new Stop(1.0, Color.TRANSPARENT));
                cachedFillTheme = themeMode;
                cachedFillTop = padTop;
                cachedFillBottom = plotBottom;
            }
            gc.save();
            gc.beginPath();
            gc.moveTo(xs[0], plotBottom);
            for (int i = 0; i < drawCount; i++) {
                gc.lineTo(xs[i], ys[i]);
            }
            gc.lineTo(xs[drawCount - 1], plotBottom);
            gc.closePath();
            gc.setFill(cachedTempFill);
            gc.fill();
            gc.restore();

            gc.setStroke(tempColor);
            gc.setLineWidth(2.4);
            gc.beginPath();
            gc.moveTo(xs[0], ys[0]);
            for (int i = 1; i < drawCount; i++) {
                gc.lineTo(xs[i], ys[i]);
            }
            gc.stroke();
        }

        // Hour ticks
        gc.setFont(FONT_11);
        gc.setFill(mutedColor);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.TOP);
        for (int i = 0; i < n; i += 3) {
            String tick = points.get(i).localTime().format(use24Hour ? FMT_24H : FMT_12H).toLowerCase(Locale.ROOT);
            gc.fillText(tick, xs[i], aqiBarY + 12);
        }

        // Hover marker & tooltip pill
        if (hoveredIndex >= 0 && hoveredIndex < n) {
            HourlyPoint hp = points.get(hoveredIndex);
            double hx = xs[hoveredIndex];
            double hy = ys[hoveredIndex];

            gc.setStroke(dark ? CROSSHAIR_DARK : CROSSHAIR_LIGHT);
            gc.setLineWidth(1.0);
            gc.strokeLine(hx, padTop, hx, plotBottom);

            gc.setFill(tempColor);
            gc.fillOval(hx - 4.5, hy - 4.5, 9, 9);

            String info = String.format(Locale.ROOT, "%s  %.0f%s  •  Rain %d%%  •  AQI %d",
                    hp.localTime().format(use24Hour ? FMT_HOVER_24H : FMT_HOVER_12H),
                    unit.formatValue(hp.temperatureCelsius()),
                    unit.getSymbol(),
                    hp.precipitationProbability(),
                    hp.usAqi());
            double pillW = 245;
            double px = Math.max(padLeft, Math.min(w - padRight - pillW, hx - pillW / 2.0));
            gc.setFill(dark ? PILL_DARK : PILL_LIGHT);
            gc.fillRoundRect(px, 2, pillW, 20, 10, 10);
            gc.setFill(textColor);
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(info, px + pillW / 2.0, 12);
        }
    }
}
