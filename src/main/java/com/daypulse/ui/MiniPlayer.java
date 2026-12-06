package com.daypulse.ui;

import com.daypulse.sound.ArtColorExtractor;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Station;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.SvgIcons;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.function.BooleanSupplier;

/**
 * Compact floating radio mini-player shown above the dock whenever a station is loaded
 * and the user is viewing another workspace. Displays station logo, name, pulsing LIVE badge,
 * play/pause button, and inline volume slider (no duration or seek bar).
 */
public class MiniPlayer extends VBox {

    private final StackPane artBadge = new StackPane();
    private final ImageView artImageView = new ImageView();
    private final javafx.scene.Node fallbackIcon = SvgIcons.sized(SvgIcons.Icon.RADIO, 16);
    private final Label titleLabel = new Label("Radio Idle");
    private final Label liveTextLabel = new Label("LIVE");
    private final Circle liveDot = new Circle(4.0, Color.web("#FF7A7A"));
    private final HBox liveBadge = new HBox(5);
    private final IconButton playPauseBtn = new IconButton(SvgIcons.Icon.PLAY, "Mini-player Play or Pause", "Play / Pause (Space)");
    private final ModernSlider volumeSlider = new ModernSlider(0.0, 1.0, 0.75);

    private FadeTransition livePulse;
    private boolean visibleState = false;
    private String lastArtStationKey = "";
    private boolean syncingVolume = false;
    private final Motion.SpringValue revealYSpring = new Motion.SpringValue(0.0, 28.0);
    private final Motion.SpringValue revealScaleSpring = new Motion.SpringValue(1.0, 28.0);
    private final FrameClock.FrameListener revealListener = this::onRevealFrame;
    private boolean revealAnimating = false;

    public MiniPlayer(PlayerEngine engine, BooleanSupplier reduceMotion, Runnable onOpenSoundPulse) {
        super(4);
        setMinWidth(USE_PREF_SIZE);
        setMaxWidth(450);
        setMaxHeight(USE_PREF_SIZE);
        setPadding(new Insets(8, 12, 8, 10));
        getStyleClass().add("dock-pill");
        setVisible(false);
        setManaged(false);
        setOpacity(0.0);

        artBadge.setMinSize(36, 36);
        artBadge.setMaxSize(36, 36);
        artBadge.setPrefSize(36, 36);
        artBadge.setStyle("-fx-background-radius: 10px; -fx-background-color: linear-gradient(to bottom right, #F472B6, #A78BFA);");

        artImageView.setFitWidth(36);
        artImageView.setFitHeight(36);
        artImageView.setPreserveRatio(false);
        artImageView.setVisible(false);
        Rectangle clip = new Rectangle(36, 36);
        clip.setArcWidth(10);
        clip.setArcHeight(10);
        artImageView.setClip(clip);
        artBadge.getChildren().addAll(fallbackIcon, artImageView);

        titleLabel.getStyleClass().add("type-12");
        titleLabel.setStyle("-fx-font-weight: bold;");
        titleLabel.setMaxWidth(175);

        liveTextLabel.getStyleClass().addAll("chip-label");
        liveBadge.getStyleClass().addAll("chip", "chip-coral");
        liveBadge.setPadding(new Insets(2, 8, 2, 7));
        liveBadge.setAlignment(Pos.CENTER_LEFT);
        liveBadge.setMinWidth(USE_PREF_SIZE);
        liveBadge.setMaxWidth(USE_PREF_SIZE);
        liveBadge.getChildren().addAll(liveDot, liveTextLabel);

        livePulse = new FadeTransition(Duration.millis(850), liveDot);
        livePulse.setFromValue(0.35);
        livePulse.setToValue(1.0);
        livePulse.setAutoReverse(true);
        livePulse.setCycleCount(Animation.INDEFINITE);

        VBox textCol = new VBox(3, titleLabel, liveBadge);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        volumeSlider.setPrefWidth(92);
        volumeSlider.setMinWidth(76);
        volumeSlider.setAccentTone(ModernSlider.AccentTone.ROSE);
        volumeSlider.setValueFormatter(v -> Math.round(v * 100.0) + "%");
        volumeSlider.setAccessibleText("Mini-player radio volume");
        volumeSlider.setValue(engine.getVolume());
        volumeSlider.valueProperty().addListener((o, ov, nv) -> {
            if (!syncingVolume) {
                engine.setVolume(nv.doubleValue());
            }
        });

        playPauseBtn.setOnAction(e -> {
            e.consume();
            engine.togglePlayPause();
        });

        HBox row = new HBox(10, artBadge, textCol, volumeSlider, playPauseBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setOnMouseClicked(e -> {
            if (e.getTarget() != playPauseBtn && !isDescendantOf(e.getTarget(), playPauseBtn)
                    && e.getTarget() != volumeSlider && !isDescendantOf(e.getTarget(), volumeSlider)) {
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
        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopRevealLoop();
            }
        });
    }

    public void update(
            PlayerState state,
            Station station,
            double volume,
            boolean onSoundPulse,
            boolean reduceMotion) {
        boolean shouldShow = station != null && !onSoundPulse && state != PlayerState.IDLE;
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

        boolean active = state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        playPauseBtn.setIcon(active ? SvgIcons.Icon.PAUSE : SvgIcons.Icon.PLAY, 15);

        updateLiveBadge(state, reduceMotion || !shouldShow);

        if (shouldShow != visibleState) {
            visibleState = shouldShow;
            animateVisibility(shouldShow, reduceMotion);
        }
    }

    /**
     * Applies a loaded station favicon and falls back cleanly to a rose tint if unavailable.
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
        artBadge.setStyle("-fx-background-radius: 10px; -fx-background-color: linear-gradient(to bottom right, "
                + c1 + ", " + c2 + ");");
    }

    private void animateVisibility(boolean show, boolean reduceMotion) {
        boolean reduced = reduceMotion || Motion.isReduceMotion();
        Duration dur = reduced ? Motion.INSTANT : Motion.FAST;
        Motion.enableSpeedCache(this);
        if (show) {
            setVisible(true);
            setManaged(true);
            FadeTransition ft = new FadeTransition(dur, this);
            ft.setFromValue(getOpacity());
            ft.setToValue(1.0);
            ft.setInterpolator(Motion.DECELERATE);
            if (!reduced) {
                revealYSpring.snapTo(18.0);
                revealYSpring.setTarget(0.0);
                revealScaleSpring.snapTo(0.95);
                revealScaleSpring.setTarget(1.0);
                setTranslateY(18.0);
                setScaleX(0.95);
                setScaleY(0.95);
                startRevealLoop();
            } else {
                stopRevealLoop();
                setTranslateY(0);
                setScaleX(1.0);
                setScaleY(1.0);
            }
            ft.setOnFinished(e -> {
                if (!revealAnimating) {
                    Motion.clearSpeedCache(this);
                }
            });
            ft.play();
        } else {
            stopRevealLoop();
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
