package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.read.AnalysisAxis;
import javafx.animation.AnimationTimer;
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

    private List<AnalysisAxis.AxisResult> axes = List.of();
    private double[] startValues = new double[5];
    private double[] currentValues = new double[5];
    private double[] targetValues = new double[5];
    private double animElapsed = MORPH_SECONDS;
    private long lastNanos = 0L;
    private ThemeMode themeMode = ThemeMode.DARK;
    private String selectedAxisId = "";
    private Consumer<AnalysisAxis.AxisResult> onAxisSelected;
    private final List<VertexHit> hitVertices = new ArrayList<>();
    private AnimationTimer morphTimer;

    public RadarChartCanvas() {
        super(310, 250);
        setOnMouseClicked(this::handleClick);
        setupTimer();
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
        if (reduceMotion) {
            System.arraycopy(targetValues, 0, currentValues, 0, 5);
            animElapsed = MORPH_SECONDS;
            morphTimer.stop();
            redraw();
        } else {
            animElapsed = 0.0;
            lastNanos = 0L;
            morphTimer.start();
        }
    }

    public void stopAnimation() {
        if (morphTimer != null) {
            morphTimer.stop();
        }
    }

    private void setupTimer() {
        morphTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double dt = lastNanos == 0L ? 0.016 : Math.min(0.05, (now - lastNanos) / 1_000_000_000.0);
                lastNanos = now;
                animElapsed = Math.min(MORPH_SECONDS, animElapsed + dt);
                double t = animElapsed / MORPH_SECONDS;
                double eased = 1.0 - Math.pow(1.0 - t, 3);
                for (int i = 0; i < 5; i++) {
                    currentValues[i] = startValues[i] + (targetValues[i] - startValues[i]) * eased;
                }
                redraw();
                if (animElapsed >= MORPH_SECONDS) {
                    stop();
                }
            }
        };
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
        Color gridStroke = dark ? Color.rgb(255, 255, 255, 0.14) : Color.rgb(15, 23, 42, 0.14);
        Color labelColor = dark ? Color.rgb(236, 240, 250, 0.88) : Color.rgb(30, 41, 59, 0.90);
        Color accent = dark ? Color.web("#60A5FA") : Color.web("#2563EB");

        double cx = w / 2.0;
        double cy = h / 2.0 + 4;
        double radius = Math.min(w, h) * 0.31;
        int n = axes.isEmpty() ? 5 : axes.size();

        double[] xs = new double[n];
        double[] ys = new double[n];

        // Rings
        gc.setStroke(gridStroke);
        gc.setLineWidth(1.0);
        for (double ring : RINGS) {
            for (int i = 0; i < n; i++) {
                double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / n);
                xs[i] = cx + Math.cos(angle) * radius * ring;
                ys[i] = cy + Math.sin(angle) * radius * ring;
            }
            gc.strokePolygon(xs, ys, n);
        }

        // Spokes & clickable labels
        gc.setFont(Font.font("Inter", FontWeight.SEMI_BOLD, 10.5));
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
                gc.setFill(sel ? Color.web("#F59E0B") : labelColor);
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
        double[] pxs = new double[n];
        double[] pys = new double[n];
        for (int i = 0; i < n; i++) {
            double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / n);
            double val = Math.max(0.06, currentValues[i]);
            pxs[i] = cx + Math.cos(angle) * radius * val;
            pys[i] = cy + Math.sin(angle) * radius * val;
        }

        gc.setFill(Color.color(accent.getRed(), accent.getGreen(), accent.getBlue(), dark ? 0.30 : 0.22));
        gc.fillPolygon(pxs, pys, n);
        gc.setStroke(accent);
        gc.setLineWidth(2.0);
        gc.strokePolygon(pxs, pys, n);

        // Dots
        for (int i = 0; i < n; i++) {
            boolean sel = axes.get(i).axisId().equals(selectedAxisId);
            gc.setFill(sel ? Color.web("#F59E0B") : accent);
            gc.fillOval(pxs[i] - 4, pys[i] - 4, 8, 8);
            hitVertices.add(new VertexHit(pxs[i], pys[i], axes.get(i)));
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
        return switch (full) {
            case "Emotional Intensity" -> "Emotion";
            case "Headline–Body Mismatch" -> "Mismatch";
            case "Balance / Hedging" -> "Hedging";
            default -> full;
        };
    }
}
