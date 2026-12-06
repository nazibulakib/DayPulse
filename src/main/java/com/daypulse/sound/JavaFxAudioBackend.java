package com.daypulse.sound;

import javafx.application.Platform;
import javafx.collections.MapChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.media.AudioEqualizer;
import javafx.scene.media.EqualizerBand;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Production {@link AudioBackend} backed by JavaFX {@link MediaPlayer} for live internet radio streams.
 * Holds a strong reference to the active player, disposes the prior player on every station switch,
 * reads container metadata if JavaFX {@code Media} surfaces it natively (no custom ICY parser),
 * and copies/normalizes off-thread spectrum bands safely before marshaling to the FX thread.
 */
public class JavaFxAudioBackend implements AudioBackend {

    private static final Logger LOG = Logger.getLogger(JavaFxAudioBackend.class.getName());

    private MediaPlayer activePlayer;
    private Listener currentListener;
    private boolean disposedCurrent = true;

    @Override
    public void open(
            Station station,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer) {
        dispose();
        this.currentListener = listener;
        this.disposedCurrent = false;

        try {
            Media media = new Media(station.effectiveStreamUrl());
            MediaPlayer player = new MediaPlayer(media);
            this.activePlayer = player;

            player.setVolume(clampUnit(effectiveVolume));
            player.setMute(muted);
            player.setAudioSpectrumNumBands(SpectrumNormalizer.DEFAULT_BANDS);
            player.setAudioSpectrumThreshold(SpectrumNormalizer.DEFAULT_THRESHOLD_DB);
            player.setAudioSpectrumInterval(0.05);
            applyEqualizerToPlayer(player, equalizer);

            media.setOnError(() -> notifyError(player, media.getError(), "Stream load error"));
            player.setOnError(() -> notifyError(player, player.getError(), "Playback error"));

            media.getMetadata().addListener((MapChangeListener<String, Object>) change -> {
                if (player == activePlayer && !disposedCurrent && listener != null) {
                    listener.onStreamMetadata(new HashMap<>(media.getMetadata()));
                }
            });

            player.setOnReady(() -> {
                if (player != activePlayer || disposedCurrent || listener == null) {
                    return;
                }
                listener.onReady(new HashMap<>(media.getMetadata()));
            });

            player.statusProperty().addListener((obs, oldStatus, newStatus) -> {
                if (player != activePlayer || disposedCurrent || listener == null) {
                    return;
                }
                if (newStatus == MediaPlayer.Status.STALLED) {
                    listener.onBuffering(true);
                } else if (newStatus == MediaPlayer.Status.PLAYING || newStatus == MediaPlayer.Status.PAUSED) {
                    listener.onBuffering(false);
                } else if (newStatus == MediaPlayer.Status.HALTED) {
                    notifyError(player, player.getError(), "Stream halted");
                }
            });

            player.setOnEndOfMedia(() -> notifyError(player, null, "Live stream ended unexpectedly"));

            player.setAudioSpectrumListener((timestamp, duration, magnitudes, phases) -> {
                if (player != activePlayer || disposedCurrent || listener == null) {
                    return;
                }
                float[] normalized = SpectrumNormalizer.normalize(
                        magnitudes, SpectrumNormalizer.DEFAULT_THRESHOLD_DB);
                Platform.runLater(() -> {
                    if (player == activePlayer && !disposedCurrent) {
                        listener.onSpectrum(normalized);
                    }
                });
            });
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Failed opening radio stream " + station.effectiveStreamUrl(), ex);
            if (listener != null) {
                listener.onError("Could not open radio stream: " + ex.getMessage());
            }
        }
    }

    @Override
    public void play() {
        if (activePlayer != null) {
            activePlayer.play();
        }
    }

    @Override
    public void pause() {
        if (activePlayer != null) {
            activePlayer.pause();
        }
    }

    @Override
    public void stop() {
        if (activePlayer != null) {
            activePlayer.stop();
        }
    }

    @Override
    public void setVolume(double effectiveVolume) {
        if (activePlayer != null) {
            activePlayer.setVolume(clampUnit(effectiveVolume));
        }
    }

    @Override
    public void setMute(boolean muted) {
        if (activePlayer != null) {
            activePlayer.setMute(muted);
        }
    }

    @Override
    public void applyEqualizer(Equalizer equalizer) {
        if (activePlayer != null) {
            applyEqualizerToPlayer(activePlayer, equalizer);
        }
    }

    @Override
    public void dispose() {
        disposedCurrent = true;
        if (activePlayer != null) {
            MediaPlayer toDispose = activePlayer;
            activePlayer = null;
            try {
                toDispose.setAudioSpectrumListener(null);
                toDispose.stop();
                toDispose.dispose();
            } catch (Exception ex) {
                LOG.log(Level.FINE, "Error disposing MediaPlayer", ex);
            }
        }
    }

    private void applyEqualizerToPlayer(MediaPlayer player, Equalizer equalizer) {
        if (equalizer == null) {
            return;
        }
        AudioEqualizer fxEq = player.getAudioEqualizer();
        fxEq.setEnabled(equalizer.isEnabled());
        ObservableList<EqualizerBand> bands = fxEq.getBands();
        double[] gains = equalizer.getBandGains();
        int count = Math.min(bands.size(), gains.length);
        for (int i = 0; i < count; i++) {
            EqualizerBand band = bands.get(i);
            band.setGain(Math.max(EqualizerBand.MIN_GAIN, Math.min(EqualizerBand.MAX_GAIN, gains[i])));
        }
    }

    private void notifyError(MediaPlayer player, MediaException error, String fallback) {
        if (player != activePlayer || disposedCurrent || currentListener == null) {
            return;
        }
        String msg = (error != null && error.getMessage() != null && !error.getMessage().isBlank())
                ? error.getMessage()
                : fallback;
        currentListener.onError(msg);
    }

    private static double clampUnit(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
