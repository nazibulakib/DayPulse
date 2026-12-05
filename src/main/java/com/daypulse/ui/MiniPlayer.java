package com.daypulse.ui;

import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Track;
import javafx.animation.FadeTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.function.BooleanSupplier;

/**
 * Compact glass pill displayed above the floating dock whenever a track is loaded
 * and the user is viewing another workspace. Clicking it opens SoundPulse.
 */
public class MiniPlayer extends VBox {

    private final StackPane artBadge = new StackPane();
    private final Label titleLabel = new Label("Not Playing");
    private final Label artistLabel = new Label("");
    private final Button playPauseBtn = new Button();
    private final ProgressBar progressBar = new ProgressBar(0.0);

    private boolean visibleState = false;

    public MiniPlayer(PlayerEngine engine, BooleanSupplier reduceMotion, Runnable onOpenSoundPulse) {
        super(6);
        setMaxWidth(420);
        setMaxHeight(USE_PREF_SIZE);
        setPadding(new Insets(10, 14, 8, 14));
        getStyleClass().add("dock-pill");
        setVisible(false);
        setManaged(false);
        setOpacity(0.0);

        artBadge.setMinSize(34, 34);
        artBadge.setPrefSize(34, 34);
        artBadge.setStyle("-fx-background-radius: 10px; -fx-background-color: linear-gradient(to bottom right, #F472B6, #A78BFA);");
        artBadge.getChildren().add(Icons.soundBars());

        titleLabel.getStyleClass().add("type-12");
        titleLabel.setStyle("-fx-font-weight: bold;");
        titleLabel.setMaxWidth(230);
        artistLabel.getStyleClass().addAll("type-12", "text-muted");
        artistLabel.setMaxWidth(230);

        VBox textCol = new VBox(1, titleLabel, artistLabel);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        playPauseBtn.getStyleClass().add("icon-btn");
        playPauseBtn.setAccessibleText("Mini-player Play or Pause");
        playPauseBtn.setGraphic(Icons.playIcon());
        playPauseBtn.setOnAction(e -> {
            e.consume();
            engine.togglePlayPause();
        });
        MotionTokens.installPressScale(playPauseBtn, reduceMotion);

        HBox row = new HBox(12, artBadge, textCol, playPauseBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setOnMouseClicked(e -> {
            if (e.getTarget() != playPauseBtn && !isDescendantOf(e.getTarget(), playPauseBtn)) {
                onOpenSoundPulse.run();
            }
        });

        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setPrefHeight(3);
        progressBar.setMinHeight(3);
        progressBar.setStyle("-fx-accent: #F472B6; -fx-control-inner-background: rgba(255,255,255,0.12);");

        getChildren().addAll(row, progressBar);
    }

    public void update(PlayerState state, Track track, long posMs, long durMs, boolean onSoundPulse, boolean reduceMotion) {
        boolean shouldShow = track != null && !onSoundPulse && state != PlayerState.IDLE;
        if (track != null) {
            titleLabel.setText(track.getTitle());
            artistLabel.setText(track.getArtist());
            int hash = Math.abs(track.getTitle().hashCode());
            String c1 = String.format("#%06X", 0x404040 | (hash & 0xBFBFBF));
            String c2 = String.format("#%06X", 0x303050 | ((hash >> 4) & 0xAFAFAF));
            artBadge.setStyle("-fx-background-radius: 10px; -fx-background-color: linear-gradient(to bottom right, " + c1 + ", " + c2 + ");");
        }
        boolean active = state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        playPauseBtn.setGraphic(active ? Icons.pauseIcon() : Icons.playIcon());

        if (track != null && track.isLiveStream()) {
            progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        } else if (durMs > 0) {
            progressBar.setProgress(Math.max(0.0, Math.min(1.0, posMs / (double) durMs)));
        } else {
            progressBar.setProgress(0.0);
        }

        if (shouldShow != visibleState) {
            visibleState = shouldShow;
            animateVisibility(shouldShow, reduceMotion);
        }
    }

    private void animateVisibility(boolean show, boolean reduceMotion) {
        Duration dur = reduceMotion ? Duration.millis(60) : MotionTokens.FAST;
        if (show) {
            setVisible(true);
            setManaged(true);
            FadeTransition ft = new FadeTransition(dur, this);
            ft.setToValue(1.0);
            if (!reduceMotion) {
                setTranslateY(14);
                TranslateTransition tt = new TranslateTransition(dur, this);
                tt.setToY(0);
                tt.play();
            } else {
                setTranslateY(0);
            }
            ft.play();
        } else {
            FadeTransition ft = new FadeTransition(dur, this);
            ft.setToValue(0.0);
            ft.setOnFinished(e -> {
                if (!visibleState) {
                    setVisible(false);
                    setManaged(false);
                }
            });
            ft.play();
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
