package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import com.daypulse.abstracts.AnalysisAxis;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Animated 5-axis pentagon radar {@link Canvas} visualizing VeriRead writing-style signals.
 * Supports smooth AnimationTimer morphs, Reduce Motion snapping, and clickable axes for highlighting.
 */
public class RadarChartCanvas extends Canvas {

    private record VertexHit(double x, double y, AnalysisAxis.AxisResult axis) {
    }

    private static final double[] RINGS = { 0.25, 0.50, 0.75, 1.00 };
    private static final double MORPH_SECONDS = 0.38;
    private static final Color GRID_DARK = Color.rgb(255, 255, 255, 0.14);
    private static final Color GRID_LIGHT = Color.rgb(15, 23, 42, 0.14);
    private static final Color LABEL_DARK = Color.rgb(236, 240, 250, 0.88);
    private static final Color LABEL_LIGHT = Color.rgb(30, 41, 59, 0.90);
    private static final Color ACCENT_DARK = Color.web("#60A5FA");
    private static final Color ACCENT_LIGHT = Color.web("#2563EB");
    private static final Color FILL_DARK = Color.rgb(96, 165, 250, 0.30);
    private static final Color FILL_LIGHT = Color.rgb(37, 99, 235, 0.22);
    private static final Color SELECTED_COLOR = Color.web("#F59E0B");
    private static final Font LABEL_FONT = Font.font("Inter", FontWeight.SEMI_BOLD, 10.5);

    private List<AnalysisAxis.AxisResult> axes = List.of();
    private final double[] startValues = new double[5];
    private final double[] currentValues = new double[5];
    private final double[] targetValues = new double[5];
    private final double[] ringXs = new double[5];
    private final double[] ringYs = new double[5];
    private final double[] polyXs = new double[5];
    private final double[] polyYs = new double[5];
    private double animElapsed = MORPH_SECONDS;
    private ThemeMode themeMode = ThemeMode.DARK;
    private String selectedAxisId = "";
    private Consumer<AnalysisAxis.AxisResult> onAxisSelected;
    private final List<VertexHit> hitVertices = new ArrayList<>();
    private final FrameClock.FrameListener frameListener = this::onMorphTick;

    public RadarChartCanvas() {
        super(310, 250);
        setOnMouseClicked(this::handleClick);
    }

    private void onMorphTick(double dt, long nowNanos) {
        animElapsed = Math.min(MORPH_SECONDS, animElapsed + dt);
        double t = animElapsed / MORPH_SECONDS;
        double eased = 1.0 - Math.pow(1.0 - t, 3);
        for (int i = 0; i < 5; i++) {
            currentValues[i] = startValues[i] + (targetValues[i] - startValues[i]) * eased;
        }
        redraw();
        if (animElapsed >= MORPH_SECONDS) {
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    public void setOnAxisSelected(Consumer<AnalysisAxis.AxisResult> handler) {
        this.onAxisSelected = handler;
    }

    public void setSelectedAxisId(String axisId) {
        this.selectedAxisId = axisId == null ? "" : axisId;
        redraw();
    }

    public void updateData(List<AnalysisAxis.AxisResult> nextAxes, ThemeMode themeMode, boolean reduceMotion) {
        this.axes = nextAxes == null ? List.of() : nextAxes;
        this.themeMode = themeMode == null ? ThemeMode.DARK : themeMode;
        int n = Math.min(5, this.axes.size());
        for (int i = 0; i < 5; i++) {
            startValues[i] = currentValues[i];
            targetValues[i] = i < n ? this.axes.get(i).score() / 100.0 : 0.0;
        }
        if (reduceMotion || Motion.isReduceMotion()) {
            System.arraycopy(targetValues, 0, currentValues, 0, 5);
            animElapsed = MORPH_SECONDS;
            FrameClock.getInstance().unregister(frameListener);
            redraw();
        } else {
            animElapsed = 0.0;
            FrameClock.getInstance().register(frameListener);
        }
    }

    public void stopAnimation() {
        FrameClock.getInstance().unregister(frameListener);
    }

    public void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 40 || h <= 40) {
            return;
        }
        GraphicsContext gc = getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);
        hitVertices.clear();

        boolean dark = themeMode == ThemeMode.DARK;
        Color gridStroke = dark ? GRID_DARK : GRID_LIGHT;
        Color labelColor = dark ? LABEL_DARK : LABEL_LIGHT;
        Color accent = dark ? ACCENT_DARK : ACCENT_LIGHT;

        double cx = w / 2.0;
        double cy = h / 2.0 + 4;
        double radius = Math.min(w, h) * 0.31;
        int n = Math.min(5, axes.isEmpty() ? 5 : axes.size());

        // Rings
        gc.setStroke(gridStroke);
        gc.setLineWidth(1.0);
        for (double ring : RINGS) {
            for (int i = 0; i < n; i++) {
                double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / n);
                ringXs[i] = cx + Math.cos(angle) * radius * ring;
                ringYs[i] = cy + Math.sin(angle) * radius * ring;
            }
            gc.strokePolygon(ringXs, ringYs, n);
        }

        // Spokes & clickable labels
        gc.setFont(LABEL_FONT);
        for (int i = 0; i < n; i++) {
            double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / n);
            double vx = cx + Math.cos(angle) * radius;
            double vy = cy + Math.sin(angle) * radius;
            gc.setStroke(gridStroke);
            gc.strokeLine(cx, cy, vx, vy);

            if (i < axes.size()) {
                AnalysisAxis.AxisResult ax = axes.get(i);
                double lx = cx + Math.cos(angle) * (radius + 22);
                double ly = cy + Math.sin(angle) * (radius + 17);
                hitVertices.add(new VertexHit(lx, ly, ax));

                boolean sel = ax.axisId().equals(selectedAxisId);
                gc.setFill(sel ? SELECTED_COLOR : labelColor);
                gc.setTextAlign(TextAlignment.CENTER);
                gc.setTextBaseline(VPos.CENTER);
                String shortLbl = shortLabel(ax.displayName()) + " " + Math.round(ax.score());
                gc.fillText(shortLbl, lx, ly);
            }
        }

        if (axes.isEmpty()) {
            return;
        }

        // Data polygon
        for (int i = 0; i < n; i++) {
            double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / n);
            double val = Math.max(0.06, currentValues[i]);
            polyXs[i] = cx + Math.cos(angle) * radius * val;
            polyYs[i] = cy + Math.sin(angle) * radius * val;
        }

        gc.setFill(dark ? FILL_DARK : FILL_LIGHT);
        gc.fillPolygon(polyXs, polyYs, n);
        gc.setStroke(accent);
        gc.setLineWidth(2.0);
        gc.strokePolygon(polyXs, polyYs, n);

        // Dots
        for (int i = 0; i < n; i++) {
            boolean sel = axes.get(i).axisId().equals(selectedAxisId);
            gc.setFill(sel ? SELECTED_COLOR : accent);
            gc.fillOval(polyXs[i] - 4, polyYs[i] - 4, 8, 8);
            hitVertices.add(new VertexHit(polyXs[i], polyYs[i], axes.get(i)));
        }
    }

    private void handleClick(MouseEvent event) {
        double x = event.getX();
        double y = event.getY();
        VertexHit closest = null;
        double bestDist = 42.0;
        for (VertexHit vh : hitVertices) {
            double d = Math.hypot(x - vh.x(), y - vh.y());
            if (d < bestDist) {
                bestDist = d;
                closest = vh;
            }
        }
        if (closest != null) {
            selectedAxisId = closest.axis().axisId();
            redraw();
            if (onAxisSelected != null) {
                onAxisSelected.accept(closest.axis());
            }
        }
    }

    private static String shortLabel(String full) {
        switch (full) {
            case "Emotional Intensity":
                return "Emotion";
            case "Headline–Body Mismatch":
                return "Mismatch";
            case "Balance / Hedging":
                return "Hedging";
            default:
                return full;
        }
    }
}
