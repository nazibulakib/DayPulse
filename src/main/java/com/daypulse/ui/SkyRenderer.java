package com.daypulse.ui;

import com.daypulse.core.ThemeMode;
import com.daypulse.weather.SkyPhase;
import com.daypulse.weather.SkyState;
import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;

import java.util.Random;

/**
 * Full-bleed Living Sky Canvas shared by all workspaces.
 * Draws astronomical sky gradients, sun/moon arcs, twinkling stars,
 * parallax clouds, pooled rain streaks, storm flashes, and AQI amber haze
 * using pre-allocated particle pools and delta-time updates.
 */
public class SkyRenderer extends StackPane {

    private static final int STAR_COUNT = 90;
    private static final int CLOUD_COUNT = 16;
    private static final int RAIN_COUNT = 160;

    private final Canvas canvas = new Canvas();
    private final Star[] stars = new Star[STAR_COUNT];
    private final Cloud[] clouds = new Cloud[CLOUD_COUNT];
    private final RainDrop[] rainDrops = new RainDrop[RAIN_COUNT];

    private SkyState skyState = SkyState.initialDay();
    private ThemeMode themeMode = ThemeMode.DARK;
    private boolean calmMode = false;
    private boolean reduceMotion = false;

    private double elapsedSeconds = 0.0;
    private double flashAlpha = 0.0;
    private double nextFlashAt = 4.5;
    private long lastFrameNanos = 0L;
    private final AnimationTimer timer;

    public SkyRenderer() {
        initPools();
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());

        widthProperty().addListener((o, ov, nv) -> render());
        heightProperty().addListener((o, ov, nv) -> render());

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (reduceMotion) {
                    return;
                }
                long minIntervalNanos = calmMode ? 33_333_333L : 16_666_666L;
                if (lastFrameNanos != 0L && (now - lastFrameNanos) < minIntervalNanos) {
                    return;
                }
                double dt = lastFrameNanos == 0L
                        ? 0.016
                        : Math.min(0.05, (now - lastFrameNanos) / 1_000_000_000.0);
                lastFrameNanos = now;
                update(dt);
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

    public void setSkyState(SkyState skyState) {
        this.skyState = skyState != null ? skyState : SkyState.initialDay();
        render();
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode != null ? themeMode : ThemeMode.DARK;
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

    private void initPools() {
        Random rng = new Random(42L);
        for (int i = 0; i < STAR_COUNT; i++) {
            stars[i] = new Star(
                    rng.nextDouble(),
                    rng.nextDouble() * 0.62,
                    0.8 + rng.nextDouble() * 1.4,
                    0.35 + rng.nextDouble() * 0.55,
                    1.0 + rng.nextDouble() * 2.2,
                    rng.nextDouble() * Math.PI * 2);
        }
        for (int i = 0; i < CLOUD_COUNT; i++) {
            clouds[i] = new Cloud(
                    rng.nextDouble() * 1.2 - 0.1,
                    0.08 + rng.nextDouble() * 0.42,
                    0.16 + rng.nextDouble() * 0.22,
                    0.055 + rng.nextDouble() * 0.06,
                    0.008 + rng.nextDouble() * 0.018);
        }
        for (int i = 0; i < RAIN_COUNT; i++) {
            rainDrops[i] = new RainDrop(
                    rng.nextDouble(),
                    rng.nextDouble(),
                    12.0 + rng.nextDouble() * 18.0,
                    0.65 + rng.nextDouble() * 0.65,
                    0.22 + rng.nextDouble() * 0.35);
        }
    }

    private void update(double dt) {
        elapsedSeconds += dt;
        double cloudWind = 1.0 + skyState.rainIntensity() * 2.2;
        for (Cloud c : clouds) {
            c.x += c.speed * cloudWind * dt;
            if (c.x - c.width * 0.6 > 1.08) {
                c.x = -c.width * 0.65;
            }
        }
        if (skyState.rainIntensity() > 0.05) {
            double rainSpeed = 0.55 + skyState.rainIntensity() * 0.95;
            for (RainDrop drop : rainDrops) {
                drop.y += drop.speed * rainSpeed * dt;
                drop.x -= 0.09 * drop.speed * dt;
                if (drop.y > 1.05 || drop.x < -0.05) {
                    drop.y = -0.04;
                    drop.x = (drop.x + 1.08) % 1.05;
                }
            }
        }
        if (skyState.storm()) {
            if (elapsedSeconds >= nextFlashAt) {
                flashAlpha = 0.28;
                nextFlashAt = elapsedSeconds + 3.5 + (elapsedSeconds * 1.7 % 4.5);
            } else {
                flashAlpha = Math.max(0.0, flashAlpha - dt * 1.6);
            }
        } else {
            flashAlpha = 0.0;
        }
    }

    private void render() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        drawSkyGradient(gc, w, h);
        drawStars(gc, w, h);
        drawCelestialBodies(gc, w, h);
        drawClouds(gc, w, h);
        drawRain(gc, w, h);
        drawAmberAqiHaze(gc, w, h);
        drawStormFlash(gc, w, h);
        drawCalmVeil(gc, w, h);
    }

    private void drawSkyGradient(GraphicsContext gc, double w, double h) {
        double overcastFactor = Math.max(skyState.rainIntensity() * 0.85,
                Math.max(0.0, skyState.cloudCover() - 0.55) * 0.9);
        SkyPhase phase = skyState.phase();

        Color top;
        Color mid;
        Color bottom;

        if (phase == SkyPhase.NIGHT) {
            top = Color.web("#050914");
            mid = Color.web("#0B1328");
            bottom = Color.web("#141F3D");
        } else if (phase == SkyPhase.DAWN) {
            top = Color.web("#131D3B");
            mid = Color.web("#3D375E");
            bottom = Color.web("#C77D63");
        } else if (phase == SkyPhase.GOLDEN_HOUR) {
            top = Color.web("#1B3668");
            mid = Color.web("#664A6D");
            bottom = Color.web("#E08B55");
        } else if (phase == SkyPhase.DUSK) {
            top = Color.web("#0C142B");
            mid = Color.web("#2B284D");
            bottom = Color.web("#7B465A");
        } else {
            if (themeMode == ThemeMode.LIGHT) {
                top = Color.web("#6BA5DB");
                mid = Color.web("#B3D4EC");
                bottom = Color.web("#F3EDE1");
            } else {
                top = Color.web("#102A54");
                mid = Color.web("#1E4B7A");
                bottom = Color.web("#386B94");
            }
        }

        if (overcastFactor > 0.05) {
            Color stormTop = Color.web("#121926");
            Color stormMid = Color.web("#1F2A3A");
            Color stormBot = Color.web("#2E3A4B");
            top = top.interpolate(stormTop, Math.min(0.88, overcastFactor));
            mid = mid.interpolate(stormMid, Math.min(0.88, overcastFactor));
            bottom = bottom.interpolate(stormBot, Math.min(0.88, overcastFactor));
        }

        LinearGradient sky = new LinearGradient(
                0, 0, 0.12, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, top),
                new Stop(0.55, mid),
                new Stop(1.0, bottom));
        gc.setFill(sky);
        gc.fillRect(0, 0, w, h);
    }

    private void drawStars(GraphicsContext gc, double w, double h) {
        double visibility = switch (skyState.phase()) {
            case NIGHT -> 1.0;
            case DAWN, DUSK -> 0.42;
            default -> 0.0;
        };
        visibility *= (1.0 - skyState.cloudCover() * 0.85);
        if (visibility <= 0.02) {
            return;
        }
        double scaleAlpha = calmMode ? 0.55 : 1.0;
        for (Star star : stars) {
            double twinkle = reduceMotion
                    ? 0.8
                    : 0.55 + 0.45 * Math.sin(elapsedSeconds * star.freq + star.phase);
            double alpha = star.baseAlpha * twinkle * visibility * scaleAlpha;
            gc.setFill(Color.rgb(235, 242, 255, Math.min(1.0, alpha)));
            gc.fillOval(star.x * w, star.y * h, star.radius, star.radius);
        }
    }

    private void drawCelestialBodies(GraphicsContext gc, double w, double h) {
        double visibility = 1.0 - skyState.cloudCover() * 0.82;
        if (visibility <= 0.05) {
            return;
        }
        if (skyState.sunArcProgress() >= 0.0) {
            double p = skyState.sunArcProgress();
            double sx = w * (0.12 + 0.76 * p);
            double sy = h * (0.76 - 0.56 * Math.sin(p * Math.PI));
            double haloRadius = Math.min(w, h) * 0.28;

            Color coreColor = (skyState.phase() == SkyPhase.GOLDEN_HOUR || skyState.phase() == SkyPhase.DAWN)
                    ? Color.rgb(255, 195, 118, 0.90 * visibility)
                    : Color.rgb(255, 240, 200, 0.92 * visibility);

            RadialGradient halo = new RadialGradient(
                    0, 0, sx, sy, haloRadius, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, coreColor),
                    new Stop(0.22, Color.rgb(255, 205, 130, 0.35 * visibility)),
                    new Stop(1.0, Color.TRANSPARENT));
            gc.setFill(halo);
            gc.fillOval(sx - haloRadius, sy - haloRadius, haloRadius * 2, haloRadius * 2);

            double discR = 18.0;
            gc.setFill(coreColor);
            gc.fillOval(sx - discR, sy - discR, discR * 2, discR * 2);
        }

        if (skyState.moonArcProgress() >= 0.0 && skyState.phase() == SkyPhase.NIGHT) {
            double mp = skyState.moonArcProgress();
            double mx = w * (0.16 + 0.68 * mp);
            double my = h * (0.68 - 0.48 * Math.sin(mp * Math.PI));
            double haloR = Math.min(w, h) * 0.16;

            RadialGradient moonGlow = new RadialGradient(
                    0, 0, mx, my, haloR, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(220, 232, 255, 0.36 * visibility)),
                    new Stop(0.5, Color.rgb(160, 188, 240, 0.12 * visibility)),
                    new Stop(1.0, Color.TRANSPARENT));
            gc.setFill(moonGlow);
            gc.fillOval(mx - haloR, my - haloR, haloR * 2, haloR * 2);

            gc.setFill(Color.rgb(236, 242, 255, 0.92 * visibility));
            gc.fillOval(mx - 14, my - 14, 28, 28);
            gc.setFill(Color.rgb(9, 16, 36, 0.94));
            gc.fillOval(mx - 6, my - 17, 24, 24);
        }
    }

    private void drawClouds(GraphicsContext gc, double w, double h) {
        double cover = skyState.cloudCover();
        if (cover <= 0.04) {
            return;
        }
        int activeClouds = Math.max(2, (int) Math.round(cover * CLOUD_COUNT));
        boolean darkSky = skyState.phase() == SkyPhase.NIGHT || skyState.rainIntensity() > 0.35;
        double baseAlpha = (calmMode ? 0.10 : 0.18) + cover * 0.18;

        Color cloudColor = darkSky
                ? Color.rgb(95, 112, 138, Math.min(0.45, baseAlpha))
                : Color.rgb(255, 255, 255, Math.min(0.42, baseAlpha));

        gc.setFill(cloudColor);
        for (int i = 0; i < activeClouds; i++) {
            Cloud c = clouds[i];
            double cx = c.x * w;
            double cy = c.y * h;
            double cw = c.width * w;
            double ch = c.height * h;

            gc.fillOval(cx, cy, cw, ch);
            gc.fillOval(cx + cw * 0.22, cy - ch * 0.28, cw * 0.62, ch * 0.92);
            gc.fillOval(cx + cw * 0.45, cy - ch * 0.10, cw * 0.50, ch * 0.82);
        }
    }

    private void drawRain(GraphicsContext gc, double w, double h) {
        double intensity = skyState.rainIntensity();
        if (intensity <= 0.05) {
            return;
        }
        int activeDrops = (int) Math.round(intensity * RAIN_COUNT);
        double alphaScale = (calmMode ? 0.50 : 1.0) * (0.45 + 0.55 * intensity);
        gc.setLineWidth(1.2 + intensity * 0.8);

        for (int i = 0; i < activeDrops; i++) {
            RainDrop drop = rainDrops[i];
            double x = drop.x * w;
            double y = drop.y * h;
            double len = drop.length * (0.7 + 0.6 * intensity);
            gc.setStroke(Color.rgb(186, 218, 255, Math.min(0.72, drop.alpha * alphaScale)));
            gc.strokeLine(x, y, x - len * 0.16, y + len);
        }

        if (intensity > 0.6) {
            LinearGradient mist = new LinearGradient(
                    0, 0.72, 0, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.TRANSPARENT),
                    new Stop(1.0, Color.rgb(34, 48, 68, 0.35 * intensity)));
            gc.setFill(mist);
            gc.fillRect(0, h * 0.70, w, h * 0.30);
        }
    }

    private void drawAmberAqiHaze(GraphicsContext gc, double w, double h) {
        double haze = skyState.amberHazeAlpha();
        if (haze <= 0.01) {
            return;
        }
        double effective = calmMode ? haze * 0.65 : haze;
        LinearGradient hazeLayer = new LinearGradient(
                0, 0.18, 0, 1.0, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.rgb(218, 146, 68, effective * 0.25)),
                new Stop(0.55, Color.rgb(232, 152, 62, effective * 0.72)),
                new Stop(1.0, Color.rgb(198, 118, 42, effective)));
        gc.setFill(hazeLayer);
        gc.fillRect(0, 0, w, h);
    }

    private void drawStormFlash(GraphicsContext gc, double w, double h) {
        if (flashAlpha <= 0.01) {
            return;
        }
        gc.setFill(Color.rgb(226, 238, 255, flashAlpha * (calmMode ? 0.35 : 0.7)));
        gc.fillRect(0, 0, w, h);
    }

    private void drawCalmVeil(GraphicsContext gc, double w, double h) {
        if (!calmMode) {
            return;
        }
        Color veil = themeMode == ThemeMode.DARK
                ? Color.rgb(11, 16, 32, 0.34)
                : Color.rgb(247, 244, 238, 0.32);
        gc.setFill(veil);
        gc.fillRect(0, 0, w, h);
    }

    private static final class Star {
        final double x;
        final double y;
        final double radius;
        final double baseAlpha;
        final double freq;
        final double phase;

        Star(double x, double y, double radius, double baseAlpha, double freq, double phase) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.baseAlpha = baseAlpha;
            this.freq = freq;
            this.phase = phase;
        }
    }

    private static final class Cloud {
        double x;
        final double y;
        final double width;
        final double height;
        final double speed;

        Cloud(double x, double y, double width, double height, double speed) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.speed = speed;
        }
    }

    private static final class RainDrop {
        double x;
        double y;
        final double length;
        final double speed;
        final double alpha;

        RainDrop(double x, double y, double length, double speed, double alpha) {
            this.x = x;
            this.y = y;
            this.length = length;
            this.speed = speed;
            this.alpha = alpha;
        }
    }
}
