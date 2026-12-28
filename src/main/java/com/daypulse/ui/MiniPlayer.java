package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import com.daypulse.logic.ArtColorExtractor;
import com.daypulse.logic.PlayerEngine;
import com.daypulse.model.PlayerState;
import com.daypulse.logic.SpectrumNormalizer;
import com.daypulse.model.Station;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.util.Duration;

import java.util.function.BooleanSupplier;

/**
 * Compact floating radio mini-player shown above the dock whenever a station is loaded
 * and the user is viewing another workspace. Displays station logo, name, pulsing LIVE badge,
 * play/pause button, and a live radio wave that smoothly morphs into the volume slider on hover.
 */
public class MiniPlayer extends VBox {

    private static final double SLOT_WIDTH = 86.0;
    private static final double SLOT_HEIGHT = 32.0;
    private static final double WAVE_HEIGHT = 28.0;

    private static final Color WAVE_DARK_START = Color.web("#38BDF8");
    private static final Color WAVE_DARK_END = Color.web("#A78BFA");
    private static final Color WAVE_LIGHT_START = Color.web("#D97706");
    private static final Color WAVE_LIGHT_END = Color.web("#B45309");

    private final PlayerEngine engine;
    private final BooleanSupplier reduceMotionSupplier;

    private final StackPane artBadge = new StackPane();
    private final ImageView artImageView = new ImageView();
    private final javafx.scene.Node fallbackIcon = SvgIcons.sized(SvgIcons.Icon.RADIO, 16);
    private final Label titleLabel = new Label("Radio Idle");
    private final Label liveTextLabel = new Label("LIVE");
    private final Circle liveDot = new Circle(4.0, Color.web("#FF7A7A"));
    private final HBox liveBadge = new HBox(5);
    private final IconButton playPauseBtn = new IconButton(SvgIcons.Icon.PLAY, "Mini-player Play or Pause", "Play / Pause (Space)");

    private final StackPane waveVolumeSlot = new StackPane();
    private final Canvas waveCanvas = new Canvas(SLOT_WIDTH, WAVE_HEIGHT);
    private final ModernSlider volumeSlider = new ModernSlider(0.0, 1.0, 0.75);

    private FadeTransition livePulse;
    private boolean visibleState = false;
    private String lastArtStationKey = "";
    private boolean syncingVolume = false;
    private ThemeMode themeMode = ThemeMode.DARK;
    private PlayerState currentPlayerState = PlayerState.IDLE;
    private double currentVolume = 0.75;
    private boolean currentMuted = false;

    private final float[] latestSpectrum = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private final float[] smoothedSpectrum = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private final float[] targetSpectrum = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private long lastLiveSpectrumNanos = 0L;
    private double waveClockSec = 0.0;
    private boolean waveLoopRunning = false;
    private LinearGradient cachedWaveGradient;
    private ThemeMode cachedGradientTheme;

    private boolean sliderDragging = false;
    private boolean focusFromMouse = false;
    private boolean showingVolume = false;
    private ParallelTransition swapTransition;

    private final Motion.SpringValue revealYSpring = new Motion.SpringValue(0.0, 28.0);
    private final Motion.SpringValue revealScaleSpring = new Motion.SpringValue(1.0, 28.0);
    private final FrameClock.FrameListener revealListener = this::onRevealFrame;
    private final FrameClock.FrameListener waveListener = this::onWaveFrame;
    private boolean revealAnimating = false;

    public MiniPlayer(PlayerEngine engine, BooleanSupplier reduceMotion, Runnable onOpenSoundPulse) {
        super(0);
        this.engine = engine;
        this.reduceMotionSupplier = reduceMotion;

        setMinWidth(USE_PREF_SIZE);
        setMaxWidth(375);
        setMinHeight(54);
        setPrefHeight(54);
        setMaxHeight(54);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().addAll("dock-pill", "mini-player-pill");
        setVisible(false);
        setManaged(false);
        setOpacity(0.0);

        artBadge.setMinSize(38, 38);
        artBadge.setMaxSize(38, 38);
        artBadge.setPrefSize(38, 38);
        artBadge.getStyleClass().add("art-badge-mini");

        artImageView.setFitWidth(38);
        artImageView.setFitHeight(38);
        artImageView.setPreserveRatio(false);
        artImageView.setVisible(false);
        Rectangle clip = new Rectangle(38, 38);
        clip.setArcWidth(38);
        clip.setArcHeight(38);
        artImageView.setClip(clip);
        artBadge.getChildren().addAll(fallbackIcon, artImageView);

        titleLabel.getStyleClass().add("type-12");
        titleLabel.setStyle("-fx-font-weight: bold;");
        titleLabel.setMaxWidth(135);

        liveTextLabel.getStyleClass().addAll("chip-label", "type-10", "type-semibold");
        liveBadge.getStyleClass().addAll("chip", "mini-live-chip", "chip-coral");
        liveBadge.setAlignment(Pos.CENTER_LEFT);
        liveBadge.setMinWidth(USE_PREF_SIZE);
        liveBadge.setMaxWidth(USE_PREF_SIZE);
        liveBadge.getChildren().addAll(liveDot, liveTextLabel);

        livePulse = new FadeTransition(Duration.millis(850), liveDot);
        livePulse.setFromValue(0.35);
        livePulse.setToValue(1.0);
        livePulse.setAutoReverse(true);
        livePulse.setCycleCount(Animation.INDEFINITE);

        VBox textCol = new VBox(2, titleLabel, liveBadge);
        textCol.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        waveCanvas.setMouseTransparent(true);

        volumeSlider.setPrefWidth(SLOT_WIDTH);
        volumeSlider.setMinWidth(SLOT_WIDTH);
        volumeSlider.setMaxWidth(SLOT_WIDTH);
        volumeSlider.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        volumeSlider.setShowValueBubble(false);
        volumeSlider.setValueFormatter(v -> Math.round(v * 100.0) + "%");
        volumeSlider.setAccessibleText("Mini-player radio volume");
        volumeSlider.setValue(engine.getVolume());
        this.currentVolume = Math.max(0.0, Math.min(1.0, engine.getVolume()));
        this.currentMuted = engine.isMuted();
        volumeSlider.setOpacity(0.0);
        volumeSlider.setScaleX(0.92);
        volumeSlider.setScaleY(0.92);
        volumeSlider.setMouseTransparent(true);
        volumeSlider.valueProperty().addListener((o, ov, nv) -> {
            if (!syncingVolume) {
                engine.setVolume(nv.doubleValue());
                currentVolume = nv.doubleValue();
            }
        });
        volumeSlider.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            focusFromMouse = true;
            sliderDragging = true;
            updateWaveVolumeSwap();
        });
        volumeSlider.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            sliderDragging = false;
            updateWaveVolumeSwap();
        });
        volumeSlider.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            focusFromMouse = false;
            updateWaveVolumeSwap();
        });
        volumeSlider.valueChangingProperty().addListener((o, ov, changing) -> {
            sliderDragging = changing;
            updateWaveVolumeSwap();
        });
        volumeSlider.focusedProperty().addListener((o, ov, focused) -> {
            if (!focused) {
                focusFromMouse = false;
            }
            updateWaveVolumeSwap();
        });

        waveVolumeSlot.setMinSize(SLOT_WIDTH, SLOT_HEIGHT);
        waveVolumeSlot.setPrefSize(SLOT_WIDTH, SLOT_HEIGHT);
        waveVolumeSlot.setMaxSize(SLOT_WIDTH, SLOT_HEIGHT);
        waveVolumeSlot.setPickOnBounds(true);
        waveVolumeSlot.setBackground(new Background(new BackgroundFill(Color.TRANSPARENT, new CornerRadii(999), Insets.EMPTY)));
        waveVolumeSlot.setAlignment(Pos.CENTER);
        waveVolumeSlot.getChildren().addAll(waveCanvas, volumeSlider);
        Tooltip.install(waveVolumeSlot, ModernTooltip.create("Hover to adjust radio volume"));
        waveVolumeSlot.hoverProperty().addListener((o, ov, hovering) -> {
            if (!hovering && !sliderDragging && focusFromMouse) {
                focusFromMouse = false;
            }
            updateWaveVolumeSwap();
        });

        playPauseBtn.setOnAction(e -> {
            e.consume();
            engine.togglePlayPause();
        });

        HBox row = new HBox(10, artBadge, textCol, waveVolumeSlot, playPauseBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setOnMouseClicked(e -> {
            if (e.getTarget() != playPauseBtn && !isDescendantOf(e.getTarget(), playPauseBtn)
                    && e.getTarget() != waveVolumeSlot && !isDescendantOf(e.getTarget(), waveVolumeSlot)) {
                onOpenSoundPulse.run();
            }
        });

        setFocusTraversable(true);
        setAccessibleText("Live radio mini-player. Press Enter to open SoundPulse.");
        setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                onOpenSoundPulse.run();
                e.consume();
            }
        });

        getChildren().add(row);

        engine.addObserver(new PlayerEngine.Observer() {
            @Override
            public void onStateChanged(PlayerState state, Station currentStation) {
                Platform.runLater(() -> {
                    currentPlayerState = state;
                    syncWaveLoopState();
                    drawWaveFrame();
                });
            }

            @Override
            public void onSpectrum(float[] normalizedBands) {
                if (normalizedBands == null || normalizedBands.length == 0) {
                    return;
                }
                int len = Math.min(latestSpectrum.length, normalizedBands.length);
                float[] copy = new float[len];
                System.arraycopy(normalizedBands, 0, copy, 0, len);
                long now = System.nanoTime();
                Platform.runLater(() -> {
                    System.arraycopy(copy, 0, latestSpectrum, 0, copy.length);
                    lastLiveSpectrumNanos = now;
                });
            }

            @Override
            public void onVolumeChanged(double volume, boolean muted) {
                Runnable apply = () -> {
                    currentVolume = Math.max(0.0, Math.min(1.0, volume));
                    currentMuted = muted;
                    syncingVolume = true;
                    try {
                        if (Math.abs(volumeSlider.getValue() - currentVolume) > 0.005) {
                            volumeSlider.setValue(currentVolume);
                        }
                    } finally {
                        syncingVolume = false;
                    }
                    syncWaveLoopState();
                    drawWaveFrame();
                };
                if (Platform.isFxApplicationThread()) {
                    apply.run();
                } else {
                    Platform.runLater(apply);
                }
            }
        });

        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopRevealLoop();
                stopWaveLoop();
            } else {
                syncWaveLoopState();
                drawWaveFrame();
                if (visibleState) {
                    revealYSpring.snapTo(0.0);
                    revealScaleSpring.snapTo(1.0);
                    setTranslateY(0.0);
                    setScaleX(1.0);
                    setScaleY(1.0);
                    setOpacity(1.0);
                }
            }
        });
        drawWaveFrame();
    }

    public void setThemeMode(ThemeMode mode) {
        this.themeMode = mode == null ? ThemeMode.DARK : mode;
        this.cachedWaveGradient = null;
        drawWaveFrame();
    }

    public boolean isShowingVolumeSlider() {
        return showingVolume;
    }

    public void update(
            PlayerState state,
            Station station,
            double volume,
            boolean onSoundPulse,
            boolean reduceMotion) {
        this.currentPlayerState = state == null ? PlayerState.IDLE : state;
        this.currentVolume = Math.max(0.0, Math.min(1.0, volume));
        this.currentMuted = engine.isMuted();

        boolean shouldShow = station != null && !onSoundPulse && currentPlayerState != PlayerState.IDLE;
        if (station != null) {
            titleLabel.setText(station.name());
            String key = station.canonicalStreamKey();
            if (!key.equals(lastArtStationKey)) {
                lastArtStationKey = key;
                applyFallbackVisuals(station);
            }
        }

        syncingVolume = true;
        try {
            if (Math.abs(volumeSlider.getValue() - volume) > 0.01) {
                volumeSlider.setValue(volume);
            }
        } finally {
            syncingVolume = false;
        }

        boolean active = currentPlayerState == PlayerState.PLAYING
                || currentPlayerState == PlayerState.BUFFERING
                || currentPlayerState == PlayerState.LOADING;
        playPauseBtn.setIcon(active ? SvgIcons.Icon.PAUSE : SvgIcons.Icon.PLAY, 15);

        updateLiveBadge(currentPlayerState, reduceMotion || !shouldShow);

        if (shouldShow != visibleState) {
            visibleState = shouldShow;
            animateVisibility(shouldShow, reduceMotion);
        }
        syncWaveLoopState();
        drawWaveFrame();
    }

    /**
     * Applies a loaded station favicon and falls back cleanly to a tinted gradient if unavailable.
     */
    public void setArtwork(Station station, Image artwork) {
        if (station == null || !station.canonicalStreamKey().equals(lastArtStationKey)) {
            return;
        }
        if (artwork != null && !artwork.isError()) {
            artImageView.setImage(artwork);
            artImageView.setVisible(true);
            fallbackIcon.setVisible(false);
        } else {
            applyFallbackVisuals(station);
        }
    }

    private void updateWaveVolumeSwap() {
        boolean focusHold = volumeSlider.isFocused() && !focusFromMouse;
        boolean shouldShowVolume = waveVolumeSlot.isHover() || sliderDragging || focusHold;
        if (shouldShowVolume == showingVolume) {
            return;
        }
        showingVolume = shouldShowVolume;
        volumeSlider.setMouseTransparent(!shouldShowVolume);
        syncWaveLoopState();

        boolean reduced = reduceMotionSupplier.getAsBoolean() || Motion.isReduceMotion();
        if (swapTransition != null) {
            swapTransition.stop();
            swapTransition = null;
        }
        if (reduced) {
            waveCanvas.setOpacity(shouldShowVolume ? 0.0 : 1.0);
            waveCanvas.setScaleX(shouldShowVolume ? 0.92 : 1.0);
            waveCanvas.setScaleY(shouldShowVolume ? 0.92 : 1.0);
            volumeSlider.setOpacity(shouldShowVolume ? 1.0 : 0.0);
            volumeSlider.setScaleX(shouldShowVolume ? 1.0 : 0.92);
            volumeSlider.setScaleY(shouldShowVolume ? 1.0 : 0.92);
            return;
        }

        Duration dur = Motion.FAST;
        FadeTransition fadeWave = new FadeTransition(dur, waveCanvas);
        fadeWave.setToValue(shouldShowVolume ? 0.0 : 1.0);
        fadeWave.setInterpolator(Motion.STANDARD);

        ScaleTransition scaleWave = new ScaleTransition(dur, waveCanvas);
        scaleWave.setToX(shouldShowVolume ? 0.92 : 1.0);
        scaleWave.setToY(shouldShowVolume ? 0.92 : 1.0);
        scaleWave.setInterpolator(Motion.STANDARD);

        FadeTransition fadeSlider = new FadeTransition(dur, volumeSlider);
        fadeSlider.setToValue(shouldShowVolume ? 1.0 : 0.0);
        fadeSlider.setInterpolator(Motion.STANDARD);

        ScaleTransition scaleSlider = new ScaleTransition(dur, volumeSlider);
        scaleSlider.setToX(shouldShowVolume ? 1.0 : 0.92);
        scaleSlider.setToY(shouldShowVolume ? 1.0 : 0.92);
        scaleSlider.setInterpolator(Motion.STANDARD);

        swapTransition = new ParallelTransition(fadeWave, scaleWave, fadeSlider, scaleSlider);
        swapTransition.play();
    }

    private void syncWaveLoopState() {
        boolean reduced = reduceMotionSupplier.getAsBoolean() || Motion.isReduceMotion();
        boolean playing = currentPlayerState == PlayerState.PLAYING;
        boolean shouldAnimate = visibleState && !showingVolume && playing && !reduced && getScene() != null;
        if (shouldAnimate && !waveLoopRunning) {
            waveLoopRunning = true;
            FrameClock.getInstance().register(waveListener);
        } else if (!shouldAnimate && waveLoopRunning) {
            stopWaveLoop();
        }
    }

    private void stopWaveLoop() {
        if (waveLoopRunning) {
            waveLoopRunning = false;
            FrameClock.getInstance().unregister(waveListener);
        }
    }

    private void onWaveFrame(double dtSeconds, long nowNanos) {
        waveClockSec += dtSeconds;
        drawWaveFrame();
    }

    private void drawWaveFrame() {
        double width = waveCanvas.getWidth();
        double height = waveCanvas.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        GraphicsContext gc = waveCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);

        boolean playing = currentPlayerState == PlayerState.PLAYING;
        boolean reduced = reduceMotionSupplier.getAsBoolean() || Motion.isReduceMotion();
        double effectiveGain = currentMuted ? 0.0 : Math.max(0.0, Math.min(1.0, currentVolume));
        boolean liveActive = playing && (System.nanoTime() - lastLiveSpectrumNanos) < 1_000_000_000L;

        if (reduced) {
            float lvl = playing ? (float) (0.20 + 0.25 * effectiveGain) : 0.0f;
            for (int i = 0; i < smoothedSpectrum.length; i++) {
                smoothedSpectrum[i] = lvl;
            }
        } else if (!playing || effectiveGain <= 0.01) {
            for (int i = 0; i < targetSpectrum.length; i++) {
                targetSpectrum[i] = 0.0f;
            }
            SpectrumNormalizer.smoothInto(smoothedSpectrum, targetSpectrum, 0.30f, 0.30f);
        } else if (liveActive && SpectrumNormalizer.hasEnergy(latestSpectrum, 0.015f)) {
            SpectrumNormalizer.shapeInto(targetSpectrum, latestSpectrum, effectiveGain);
            SpectrumNormalizer.smoothInto(smoothedSpectrum, targetSpectrum, 0.68f, 0.24f);
        } else {
            double ampScale = 0.32 + 0.68 * effectiveGain;
            double beatPulse = 0.58 + 0.42 * Math.sin(waveClockSec * 5.0 + Math.sin(waveClockSec * 1.8));
            for (int i = 0; i < targetSpectrum.length; i++) {
                double ratio = i / (double) Math.max(1, targetSpectrum.length - 1);
                double bassTilt = 1.0 - ratio * 0.38;
                double wA = 0.5 + 0.5 * Math.sin(waveClockSec * 6.4 - i * 0.36);
                double wB = 0.5 + 0.5 * Math.cos(waveClockSec * 9.8 + i * 0.58);
                double level = (0.16 + 0.62 * beatPulse * (0.58 * wA + 0.42 * wB)) * bassTilt * ampScale;
                targetSpectrum[i] = (float) Math.max(0.06, Math.min(0.95, level));
            }
            SpectrumNormalizer.smoothInto(smoothedSpectrum, targetSpectrum, 0.58f, 0.24f);
        }

        if (cachedWaveGradient == null || cachedGradientTheme != themeMode) {
            Color c1 = themeMode == ThemeMode.DARK ? WAVE_DARK_START : WAVE_LIGHT_START;
            Color c2 = themeMode == ThemeMode.DARK ? WAVE_DARK_END : WAVE_LIGHT_END;
            cachedWaveGradient = new LinearGradient(
                    0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                    new Stop(0.0, c1),
                    new Stop(1.0, c2));
            cachedGradientTheme = themeMode;
        }

        int pts = 44;
        double padX = 5.0;
        double step = (width - padX * 2) / (pts - 1);
        double midY = height * 0.5;
        double amp = height * 0.40;
        int usableBins = Math.min(smoothedSpectrum.length, 44);

        gc.setGlobalAlpha((!playing || effectiveGain <= 0.01) ? 0.45 : 1.0);
        gc.setStroke(cachedWaveGradient);
        gc.setLineWidth(2.3);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.beginPath();
        for (int i = 0; i < pts; i++) {
            double u = i / (double) (pts - 1);
            int bin = (int) Math.round(u * (usableBins - 1));
            float mag = smoothedSpectrum[Math.min(smoothedSpectrum.length - 1, bin)];
            double window = Math.sin(u * Math.PI);
            double carrier = Math.sin(u * Math.PI * 5.0 - waveClockSec * 8.5);
            double offset = (!playing || mag <= 0.03f) ? 0.0 : carrier * mag * amp * (0.25 + 0.75 * window);
            double x = padX + i * step;
            double y = midY + offset;
            if (i == 0) {
                gc.moveTo(x, y);
            } else {
                gc.lineTo(x, y);
            }
        }
        gc.stroke();
        gc.setGlobalAlpha(1.0);
    }

    private void updateLiveBadge(PlayerState state, boolean pausePulse) {
        liveBadge.getStyleClass().removeAll("chip-coral", "chip-amber", "chip-blue");
        if (state == PlayerState.PLAYING) {
            liveBadge.getStyleClass().add("chip-coral");
            liveDot.setFill(Color.web("#FF7A7A"));
            liveTextLabel.setText("LIVE");
            if (pausePulse || Motion.isReduceMotion()) {
                livePulse.stop();
                liveDot.setOpacity(1.0);
            } else if (livePulse.getStatus() != Animation.Status.RUNNING) {
                livePulse.play();
            }
        } else if (state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            liveBadge.getStyleClass().add("chip-amber");
            liveDot.setFill(Color.web("#FFB86B"));
            liveTextLabel.setText("TUNING");
            livePulse.stop();
            liveDot.setOpacity(1.0);
        } else if (state == PlayerState.ERROR) {
            liveBadge.getStyleClass().add("chip-coral");
            liveDot.setFill(Color.web("#FF7A7A"));
            liveTextLabel.setText("OFFLINE");
            livePulse.stop();
            liveDot.setOpacity(1.0);
        } else {
            liveBadge.getStyleClass().add("chip-blue");
            liveDot.setFill(Color.web("#7CC4FF"));
            liveTextLabel.setText("PAUSED");
            livePulse.stop();
            liveDot.setOpacity(0.85);
        }
    }

    private void applyFallbackVisuals(Station station) {
        artImageView.setImage(null);
        artImageView.setVisible(false);
        fallbackIcon.setVisible(true);
        Color[] pair = ArtColorExtractor.gradientPair(station.name());
        String c1 = ArtColorExtractor.toCssRgba(pair[0], 0.92);
        String c2 = ArtColorExtractor.toCssRgba(pair[1], 0.92);
        artBadge.setStyle("-fx-background-radius: 999px; -fx-background-color: linear-gradient(to bottom right, "
                + c1 + ", " + c2 + ");");
    }

    private void animateVisibility(boolean show, boolean reduceMotion) {
        boolean reduced = reduceMotion || Motion.isReduceMotion();
        Duration dur = reduced ? Motion.INSTANT : Motion.FAST;
        Motion.enableSpeedCache(this);
        if (show) {
            setVisible(true);
            setManaged(true);
            if (!reduced && getScene() != null) {
                FadeTransition ft = new FadeTransition(dur, this);
                ft.setFromValue(getOpacity());
                ft.setToValue(1.0);
                ft.setInterpolator(Motion.DECELERATE);
                revealYSpring.snapTo(18.0);
                revealYSpring.setTarget(0.0);
                revealScaleSpring.snapTo(0.95);
                revealScaleSpring.setTarget(1.0);
                setTranslateY(18.0);
                setScaleX(0.95);
                setScaleY(0.95);
                startRevealLoop();
                ft.setOnFinished(e -> {
                    if (!revealAnimating) {
                        Motion.clearSpeedCache(this);
                    }
                });
                ft.play();
            } else {
                stopRevealLoop();
                revealYSpring.snapTo(0.0);
                revealScaleSpring.snapTo(1.0);
                setTranslateY(0.0);
                setScaleX(1.0);
                setScaleY(1.0);
                setOpacity(1.0);
                Motion.clearSpeedCache(this);
            }
        } else {
            stopRevealLoop();
            stopWaveLoop();
            FadeTransition ft = new FadeTransition(dur, this);
            ft.setToValue(0.0);
            ft.setInterpolator(Motion.ACCELERATE);
            ft.setOnFinished(e -> {
                Motion.clearSpeedCache(this);
                if (!visibleState) {
                    setVisible(false);
                    setManaged(false);
                }
            });
            ft.play();
        }
    }

    private void startRevealLoop() {
        if (!revealAnimating && getScene() != null) {
            revealAnimating = true;
            FrameClock.getInstance().register(revealListener);
        }
    }

    private void stopRevealLoop() {
        if (revealAnimating) {
            revealAnimating = false;
            FrameClock.getInstance().unregister(revealListener);
            Motion.clearSpeedCache(this);
        }
    }

    private void onRevealFrame(double dtSeconds, long nowNanos) {
        boolean yMoving = revealYSpring.step(dtSeconds);
        boolean sMoving = revealScaleSpring.step(dtSeconds);
        setTranslateY(revealYSpring.getValue());
        double sc = revealScaleSpring.getValue();
        setScaleX(sc);
        setScaleY(sc);
        if (!yMoving && !sMoving) {
            setTranslateY(0.0);
            setScaleX(1.0);
            setScaleY(1.0);
            stopRevealLoop();
        }
    }

    private static boolean isDescendantOf(Object target, Region parent) {
        if (!(target instanceof javafx.scene.Node node)) {
            return false;
        }
        javafx.scene.Node cur = node;
        while (cur != null) {
            if (cur == parent) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }
}
