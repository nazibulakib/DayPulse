package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import com.daypulse.model.SkyPhase;
import com.daypulse.model.SkyState;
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
    private static final int ALPHA_BUCKETS = 20;

    private static final Color NIGHT_TOP = Color.web("#070B14");
    private static final Color NIGHT_MID = Color.web("#0B0F18");
    private static final Color NIGHT_BOT = Color.web("#111827");
    private static final Color DAWN_TOP = Color.web("#131D3B");
    private static final Color DAWN_MID = Color.web("#3D375E");
    private static final Color DAWN_BOT = Color.web("#C77D63");
    private static final Color GOLDEN_TOP = Color.web("#1B3668");
    private static final Color GOLDEN_MID = Color.web("#664A6D");
    private static final Color GOLDEN_BOT = Color.web("#E08B55");
    private static final Color DUSK_TOP = Color.web("#0C142B");
    private static final Color DUSK_MID = Color.web("#2B284D");
    private static final Color DUSK_BOT = Color.web("#7B465A");
    private static final Color DAY_LIGHT_TOP = Color.web("#90BEE6");
    private static final Color DAY_LIGHT_MID = Color.web("#C4DDF0");
    private static final Color DAY_LIGHT_BOT = Color.web("#F3EDE1");
    private static final Color LIGHT_NIGHT_TOP = Color.web("#D4DCEB");
    private static final Color LIGHT_NIGHT_MID = Color.web("#E3E4EC");
    private static final Color LIGHT_NIGHT_BOT = Color.web("#F4EFE6");
    private static final Color LIGHT_DAWN_TOP = Color.web("#DAE2F2");
    private static final Color LIGHT_DAWN_MID = Color.web("#EFE1D6");
    private static final Color LIGHT_DAWN_BOT = Color.web("#F7EFE6");
    private static final Color LIGHT_GOLDEN_TOP = Color.web("#DCE7F4");
    private static final Color LIGHT_GOLDEN_MID = Color.web("#F4E0CC");
    private static final Color LIGHT_GOLDEN_BOT = Color.web("#F9F0E4");
    private static final Color LIGHT_DUSK_TOP = Color.web("#D6DCEB");
    private static final Color LIGHT_DUSK_MID = Color.web("#E8DCE5");
    private static final Color LIGHT_DUSK_BOT = Color.web("#F4ECE6");
    private static final Color LIGHT_STORM_TOP = Color.web("#CBD5E2");
    private static final Color LIGHT_STORM_MID = Color.web("#DDE2EA");
    private static final Color LIGHT_STORM_BOT = Color.web("#ECE8DF");
    private static final Color DAY_DARK_TOP = Color.web("#102A54");
    private static final Color DAY_DARK_MID = Color.web("#1E4B7A");
    private static final Color DAY_DARK_BOT = Color.web("#386B94");
    private static final Color STORM_TOP = Color.web("#121926");
    private static final Color STORM_MID = Color.web("#1F2A3A");
    private static final Color STORM_BOT = Color.web("#2E3A4B");
    private static final Color MOON_DISC = Color.rgb(236, 242, 255, 0.92);
    private static final Color MOON_SHADOW = Color.rgb(9, 13, 22, 0.96);
    private static final Color VEIL_DARK = Color.rgb(11, 16, 32, 0.34);
    private static final Color VEIL_LIGHT = Color.rgb(247, 244, 238, 0.32);

    private static final Color[] STAR_PALETTE = buildPalette(235, 242, 255);
    private static final Color[] RAIN_PALETTE = buildPalette(186, 218, 255);
    private static final Color[] FLASH_PALETTE = buildPalette(226, 238, 255);
    private static final Color[] CLOUD_DARK_PALETTE = buildPaletteMax(95, 112, 138, 0.45);
    private static final Color[] CLOUD_DAY_PALETTE = buildPaletteMax(255, 255, 255, 0.42);
    private static final Color[] SUN_CORE_GOLD = buildPaletteMax(255, 195, 118, 0.90);
    private static final Color[] SUN_CORE_DAY = buildPaletteMax(255, 240, 200, 0.92);
    private static final Color[] MOON_DISC_PALETTE = buildPaletteMax(236, 242, 255, 0.92);
    private static final RadialGradient[] SUN_HALO_GOLD = buildSunHalos(255, 195, 118, 0.90);
    private static final RadialGradient[] SUN_HALO_DAY = buildSunHalos(255, 240, 200, 0.92);
    private static final RadialGradient[] MOON_HALO = buildMoonHalos();

    private static Color[] buildPalette(int r, int g, int b) {
        return buildPaletteMax(r, g, b, 1.0);
    }

    private static Color[] buildPaletteMax(int r, int g, int b, double maxAlpha) {
        Color[] colors = new Color[ALPHA_BUCKETS + 1];
        for (int i = 0; i <= ALPHA_BUCKETS; i++) {
            colors[i] = Color.rgb(r, g, b, (i / (double) ALPHA_BUCKETS) * maxAlpha);
        }
        return colors;
    }

    private static RadialGradient[] buildSunHalos(int r, int g, int b, double maxCore) {
        RadialGradient[] halos = new RadialGradient[ALPHA_BUCKETS + 1];
        for (int i = 0; i <= ALPHA_BUCKETS; i++) {
            double v = i / (double) ALPHA_BUCKETS;
            halos[i] = new RadialGradient(
                    0, 0, 0, 0, 1.0, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(r, g, b, maxCore * v)),
                    new Stop(0.22, Color.rgb(255, 205, 130, 0.35 * v)),
                    new Stop(1.0, Color.TRANSPARENT));
        }
        return halos;
    }

    private static RadialGradient[] buildMoonHalos() {
        RadialGradient[] halos = new RadialGradient[ALPHA_BUCKETS + 1];
        for (int i = 0; i <= ALPHA_BUCKETS; i++) {
            double v = i / (double) ALPHA_BUCKETS;
            halos[i] = new RadialGradient(
                    0, 0, 0, 0, 1.0, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(220, 232, 255, 0.36 * v)),
                    new Stop(0.5, Color.rgb(160, 188, 240, 0.12 * v)),
                    new Stop(1.0, Color.TRANSPARENT));
        }
        return halos;
    }

    private LinearGradient cachedSkyGradient;
    private SkyPhase cachedSkyPhase;
    private ThemeMode cachedSkyTheme;
    private int cachedOvercastBucket = -1;

    private LinearGradient cachedHazeGradient;
    private ThemeMode cachedHazeTheme;
    private int cachedHazeBucket = -1;

    private LinearGradient cachedRainMist;
    private int cachedMistBucket = -1;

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
    private double calmAccumulator = 0.0;
    private boolean started = false;
    private final FrameClock.FrameListener frameListener;

    public SkyRenderer() {
        initPools();
        setMinSize(0, 0);
        setPrefSize(0, 0);
        canvas.setManaged(false);
        getChildren().add(canvas);

        frameListener = (dtSeconds, nowNanos) -> {
            if (reduceMotion) {
                return;
            }
            if (calmMode) {
                calmAccumulator += dtSeconds;
                if (calmAccumulator < 0.032) {
                    return;
                }
                double stepDt = Math.min(FrameClock.MAX_DT_SECONDS, calmAccumulator);
                calmAccumulator = 0.0;
                update(stepDt);
            } else {
                calmAccumulator = 0.0;
                update(dtSeconds);
            }
            render();
        };
    }

    @Override
    protected void layoutChildren() {
        double w = Math.max(1.0, getWidth());
        double h = Math.max(1.0, getHeight());
        if (Math.abs(canvas.getWidth() - w) > 0.5 || Math.abs(canvas.getHeight() - h) > 0.5) {
            canvas.setWidth(w);
            canvas.setHeight(h);
        }
        canvas.relocate(0, 0);
        render();
    }

    public void start() {
        started = true;
        if (!reduceMotion) {
            calmAccumulator = 0.0;
            FrameClock.getInstance().register(frameListener);
        }
        render();
    }

    public void stop() {
        started = false;
        FrameClock.getInstance().unregister(frameListener);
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
            FrameClock.getInstance().unregister(frameListener);
        } else if (started) {
            calmAccumulator = 0.0;
            FrameClock.getInstance().register(frameListener);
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
        int overcastBucket = (int) Math.round(Math.min(0.88, overcastFactor) * 40.0);

        if (cachedSkyGradient == null
                || cachedSkyPhase != phase
                || cachedSkyTheme != themeMode
                || cachedOvercastBucket != overcastBucket) {
            Color top;
            Color mid;
            Color bottom;
            if (themeMode == ThemeMode.LIGHT) {
                switch (phase) {
                    case NIGHT:
                        top = LIGHT_NIGHT_TOP; mid = LIGHT_NIGHT_MID; bottom = LIGHT_NIGHT_BOT;
                        break;
                    case DAWN:
                        top = LIGHT_DAWN_TOP; mid = LIGHT_DAWN_MID; bottom = LIGHT_DAWN_BOT;
                        break;
                    case GOLDEN_HOUR:
                        top = LIGHT_GOLDEN_TOP; mid = LIGHT_GOLDEN_MID; bottom = LIGHT_GOLDEN_BOT;
                        break;
                    case DUSK:
                        top = LIGHT_DUSK_TOP; mid = LIGHT_DUSK_MID; bottom = LIGHT_DUSK_BOT;
                        break;
                    default:
                        top = DAY_LIGHT_TOP; mid = DAY_LIGHT_MID; bottom = DAY_LIGHT_BOT;
                        break;
                }
            } else if (phase == SkyPhase.NIGHT) {
                top = NIGHT_TOP; mid = NIGHT_MID; bottom = NIGHT_BOT;
            } else if (phase == SkyPhase.DAWN) {
                top = DAWN_TOP; mid = DAWN_MID; bottom = DAWN_BOT;
            } else if (phase == SkyPhase.GOLDEN_HOUR) {
                top = GOLDEN_TOP; mid = GOLDEN_MID; bottom = GOLDEN_BOT;
            } else if (phase == SkyPhase.DUSK) {
                top = DUSK_TOP; mid = DUSK_MID; bottom = DUSK_BOT;
            } else {
                top = DAY_DARK_TOP; mid = DAY_DARK_MID; bottom = DAY_DARK_BOT;
            }
            if (overcastFactor > 0.05) {
                double blend = overcastBucket / 40.0;
                Color oTop = themeMode == ThemeMode.LIGHT ? LIGHT_STORM_TOP : STORM_TOP;
                Color oMid = themeMode == ThemeMode.LIGHT ? LIGHT_STORM_MID : STORM_MID;
                Color oBot = themeMode == ThemeMode.LIGHT ? LIGHT_STORM_BOT : STORM_BOT;
                top = top.interpolate(oTop, blend);
                mid = mid.interpolate(oMid, blend);
                bottom = bottom.interpolate(oBot, blend);
            }
            cachedSkyGradient = new LinearGradient(
                    0, 0, 0.12, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, top),
                    new Stop(0.55, mid),
                    new Stop(1.0, bottom));
            cachedSkyPhase = phase;
            cachedSkyTheme = themeMode;
            cachedOvercastBucket = overcastBucket;
        }
        gc.setFill(cachedSkyGradient);
        gc.fillRect(0, 0, w, h);
    }

    private void drawStars(GraphicsContext gc, double w, double h) {
        if (themeMode == ThemeMode.LIGHT) {
            return;
        }
        double visibility;
        switch (skyState.phase()) {
            case NIGHT:
                visibility = 1.0;
                break;
            case DAWN:
            case DUSK:
                visibility = 0.42;
                break;
            default:
                visibility = 0.0;
                break;
        }
        visibility *= (1.0 - skyState.cloudCover() * 0.85);
        if (visibility <= 0.02) {
            return;
        }
        double scaleAlpha = calmMode ? 0.55 : 1.0;
        for (Star star : stars) {
            double twinkle = reduceMotion
                    ? 0.8
                    : 0.55 + 0.45 * Math.sin(elapsedSeconds * star.freq + star.phase);
            double alpha = Math.max(0.0, Math.min(1.0, star.baseAlpha * twinkle * visibility * scaleAlpha));
            int bucket = Math.min(ALPHA_BUCKETS, Math.max(0, (int) Math.round(alpha * ALPHA_BUCKETS)));
            gc.setFill(STAR_PALETTE[bucket]);
            gc.fillOval(star.x * w, star.y * h, star.radius, star.radius);
        }
    }

    private void drawCelestialBodies(GraphicsContext gc, double w, double h) {
        if (calmMode) {
            return;
        }
        double visibility = 1.0 - skyState.cloudCover() * 0.82;
        if (visibility <= 0.05) {
            return;
        }
        int visBucket = Math.min(ALPHA_BUCKETS, Math.max(0, (int) Math.round(visibility * ALPHA_BUCKETS)));
        boolean showLightFallbackSun = themeMode == ThemeMode.LIGHT && skyState.sunArcProgress() < 0.0;
        if (skyState.sunArcProgress() >= 0.0 || showLightFallbackSun) {
            double p = skyState.sunArcProgress() >= 0.0 ? skyState.sunArcProgress() : 0.72;
            double sx = w * (0.92 + 0.04 * p);
            double sy = h * (0.18 - 0.04 * Math.sin(p * Math.PI));
            double haloRadius = Math.min(w, h) * 0.11;

            boolean warmSun = skyState.phase() == SkyPhase.GOLDEN_HOUR || skyState.phase() == SkyPhase.DAWN;
            RadialGradient halo = warmSun ? SUN_HALO_GOLD[visBucket] : SUN_HALO_DAY[visBucket];
            Color coreColor = warmSun ? SUN_CORE_GOLD[visBucket] : SUN_CORE_DAY[visBucket];

            gc.save();
            gc.translate(sx, sy);
            gc.scale(haloRadius, haloRadius);
            gc.setFill(halo);
            gc.fillOval(-1.0, -1.0, 2.0, 2.0);
            gc.restore();

            double discR = 13.0;
            gc.setFill(coreColor);
            gc.fillOval(sx - discR, sy - discR, discR * 2, discR * 2);
        }

        if (themeMode == ThemeMode.DARK && skyState.moonArcProgress() >= 0.0 && skyState.phase() == SkyPhase.NIGHT) {
            double mp = skyState.moonArcProgress();
            double mx = w * (0.935 + 0.025 * mp);
            double my = h * (0.17 - 0.03 * Math.sin(mp * Math.PI));
            double haloR = Math.min(w, h) * 0.095;

            gc.save();
            gc.translate(mx, my);
            gc.scale(haloR, haloR);
            gc.setFill(MOON_HALO[visBucket]);
            gc.fillOval(-1.0, -1.0, 2.0, 2.0);
            gc.restore();

            gc.setFill(MOON_DISC_PALETTE[visBucket]);
            gc.fillOval(mx - 14, my - 14, 28, 28);
            gc.setFill(MOON_SHADOW);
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
        double normAlpha = darkSky ? Math.min(1.0, baseAlpha / 0.45) : Math.min(1.0, baseAlpha / 0.42);
        int bucket = Math.min(ALPHA_BUCKETS, Math.max(0, (int) Math.round(normAlpha * ALPHA_BUCKETS)));
        Color cloudColor = darkSky ? CLOUD_DARK_PALETTE[bucket] : CLOUD_DAY_PALETTE[bucket];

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
            double alpha = Math.min(0.72, drop.alpha * alphaScale);
            int bucket = Math.min(ALPHA_BUCKETS, Math.max(1, (int) Math.round(alpha * ALPHA_BUCKETS)));
            gc.setStroke(RAIN_PALETTE[bucket]);
            gc.strokeLine(x, y, x - len * 0.16, y + len);
        }

        if (intensity > 0.6) {
            int mistBucket = (int) Math.round(intensity * 20.0);
            if (cachedRainMist == null || cachedMistBucket != mistBucket) {
                cachedMistBucket = mistBucket;
                cachedRainMist = new LinearGradient(
                        0, 0.72, 0, 1, true, CycleMethod.NO_CYCLE,
                        new Stop(0.0, Color.TRANSPARENT),
                        new Stop(1.0, Color.rgb(34, 48, 68, 0.35 * (mistBucket / 20.0))));
            }
            gc.setFill(cachedRainMist);
            gc.fillRect(0, h * 0.70, w, h * 0.30);
        }
    }

    private void drawAmberAqiHaze(GraphicsContext gc, double w, double h) {
        double haze = skyState.amberHazeAlpha();
        if (haze <= 0.01) {
            return;
        }
        double effective = calmMode ? haze * 0.55 : haze;
        int hazeBucket = (int) Math.round(effective * 50.0);
        if (cachedHazeGradient == null || cachedHazeTheme != themeMode || cachedHazeBucket != hazeBucket) {
            cachedHazeTheme = themeMode;
            cachedHazeBucket = hazeBucket;
            double b = hazeBucket / 50.0;
            if (themeMode == ThemeMode.DARK) {
                cachedHazeGradient = new LinearGradient(
                        0, 0.35, 0, 1.0, true, CycleMethod.NO_CYCLE,
                        new Stop(0.0, Color.rgb(11, 15, 24, 0.0)),
                        new Stop(0.65, Color.rgb(190, 120, 60, b * 0.06)),
                        new Stop(1.0, Color.rgb(190, 120, 60, b * 0.10)));
            } else {
                cachedHazeGradient = new LinearGradient(
                        0, 0.25, 0, 1.0, true, CycleMethod.NO_CYCLE,
                        new Stop(0.0, Color.rgb(218, 146, 68, b * 0.08)),
                        new Stop(0.60, Color.rgb(225, 150, 70, b * 0.22)),
                        new Stop(1.0, Color.rgb(198, 122, 48, b * 0.34)));
            }
        }
        gc.setFill(cachedHazeGradient);
        gc.fillRect(0, 0, w, h);
    }

    private void drawStormFlash(GraphicsContext gc, double w, double h) {
        if (flashAlpha <= 0.01) {
            return;
        }
        double alpha = Math.min(1.0, flashAlpha * (calmMode ? 0.35 : 0.7));
        int bucket = Math.min(ALPHA_BUCKETS, Math.max(0, (int) Math.round(alpha * ALPHA_BUCKETS)));
        gc.setFill(FLASH_PALETTE[bucket]);
        gc.fillRect(0, 0, w, h);
    }

    private void drawCalmVeil(GraphicsContext gc, double w, double h) {
        if (!calmMode) {
            return;
        }
        gc.setFill(themeMode == ThemeMode.DARK ? VEIL_DARK : VEIL_LIGHT);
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
