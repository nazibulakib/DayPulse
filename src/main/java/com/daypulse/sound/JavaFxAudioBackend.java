package com.daypulse.sound;

import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.scene.media.AudioEqualizer;
import javafx.scene.media.EqualizerBand;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Production {@link AudioBackend} backed by JavaFX {@link MediaPlayer}.
 * Holds a strong reference to the active player, disposes the prior player on
 * every track switch, reapplies volume/EQ/spectrum settings, and copies off-thread
 * spectrum data safely to the JavaFX Application Thread.
 */
public class JavaFxAudioBackend implements AudioBackend {

    private static final Logger LOG = Logger.getLogger(JavaFxAudioBackend.class.getName());

    // Strong reference prevents GC from stopping active playback.
    private MediaPlayer activePlayer;
    private Listener currentListener;
    private boolean disposedCurrent = true;

    @Override
    public void open(
            Track track,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer,
            long startPositionMillis) {
        dispose();
        this.currentListener = listener;
        this.disposedCurrent = false;

        try {
            Media media = new Media(track.getMediaUri());
            MediaPlayer player = new MediaPlayer(media);
            this.activePlayer = player;

            player.setVolume(clampUnit(effectiveVolume));
            player.setMute(muted);
            player.setAudioSpectrumNumBands(SpectrumNormalizer.DEFAULT_BANDS);
            player.setAudioSpectrumThreshold(SpectrumNormalizer.DEFAULT_THRESHOLD_DB);
            player.setAudioSpectrumInterval(0.05);
            applyEqualizerToPlayer(player, equalizer);

            media.setOnError(() -> notifyError(player, media.getError(), "Media load error"));
            player.setOnError(() -> notifyError(player, player.getError(), "Playback error"));

            player.setOnReady(() -> {
                if (player != activePlayer || disposedCurrent) {
                    return;
                }
                if (startPositionMillis > 0 && track.isSeekable()) {
                    player.seek(Duration.millis(startPositionMillis));
                }
                Duration total = media.getDuration();
                long durationMs = (total != null && !total.isUnknown() && !total.isIndefinite())
                        ? (long) total.toMillis()
                        : -1L;
                Map<String, Object> metaCopy = new HashMap<>(media.getMetadata());
                listener.onReady(durationMs, metaCopy);
            });

            player.statusProperty().addListener((obs, oldStatus, newStatus) -> {
                if (player != activePlayer || disposedCurrent) {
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

            player.currentTimeProperty().addListener((obs, oldTime, newTime) -> {
                if (player != activePlayer || disposedCurrent || newTime == null) {
                    return;
                }
                listener.onPosition((long) newTime.toMillis());
            });

            player.setOnEndOfMedia(() -> {
                if (player == activePlayer && !disposedCurrent) {
                    listener.onEndOfMedia();
                }
            });

            player.setAudioSpectrumListener((timestamp, duration, magnitudes, phases) -> {
                if (player != activePlayer || disposedCurrent) {
                    return;
                }
                // Copy and normalize immediately off the FX thread because JavaFX reuses magnitudes[].
                float[] normalized = SpectrumNormalizer.normalize(
                        magnitudes, SpectrumNormalizer.DEFAULT_THRESHOLD_DB);
                Platform.runLater(() -> {
                    if (player == activePlayer && !disposedCurrent) {
                        listener.onSpectrum(normalized);
                    }
                });
            });
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Failed opening track " + track.getMediaUri(), ex);
            if (listener != null) {
                listener.onError("Could not open audio stream: " + ex.getMessage());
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
    public void seekMillis(long positionMillis) {
        if (activePlayer != null) {
            activePlayer.seek(Duration.millis(Math.max(0L, positionMillis)));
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

    private void notifyError(MediaPlayer source, MediaException err, String fallback) {
        if (source != activePlayer || disposedCurrent) {
            return;
        }
        String msg = (err != null && err.getMessage() != null && !err.getMessage().isBlank())
                ? err.getMessage()
                : fallback;
        if (currentListener != null) {
            currentListener.onError(msg);
        }
    }

    private static double clampUnit(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
