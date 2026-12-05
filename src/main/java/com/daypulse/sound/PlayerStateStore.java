package com.daypulse.sound;

import com.daypulse.data.Vault;
import com.daypulse.util.VaultException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persists and restores SoundPulse queue, resume track/position, volume, EQ,
 * shuffle, and repeat mode inside {@code ~/.daypulse/player-state.json}.
 */
public class PlayerStateStore {

    private static final Logger LOG = Logger.getLogger(PlayerStateStore.class.getName());

    public record TrackEntry(
            String type,
            String id,
            String title,
            String artist,
            String album,
            String artworkUri,
            String mediaOrPath,
            String sourceLabel,
            String licenseLabel,
            long durationMillis,
            String stationUuid,
            String countryCode,
            String codec,
            int bitrate,
            String tags) {

        public static TrackEntry fromTrack(Track t) {
            if (t instanceof LocalTrack lt) {
                return new TrackEntry("LOCAL", lt.getId(), lt.getTitle(), lt.getArtist(), lt.getAlbum(),
                        lt.getArtworkUri(), lt.getFilePath(), lt.getSourceLabel(), lt.getLicenseLabel(),
                        lt.getDurationMillis(), "", "", "", 0, "");
            }
            if (t instanceof RadioStationTrack rt) {
                return new TrackEntry("RADIO", rt.getId(), rt.getTitle(), rt.getArtist(), rt.getAlbum(),
                        rt.getArtworkUri(), rt.getStreamUrl(), rt.getSourceLabel(), rt.getLicenseLabel(),
                        -1L, rt.getStationUuid(), rt.getCountryCode(), rt.getCodec(), rt.getBitrate(), rt.getTags());
            }
            return new TrackEntry("REMOTE", t.getId(), t.getTitle(), t.getArtist(), t.getAlbum(),
                    t.getArtworkUri(), t.getMediaUri(), t.getSourceLabel(), t.getLicenseLabel(),
                    t.getDurationMillis(), "", "", "", 0, "");
        }

        public Track toTrack() {
            return switch (type == null ? "" : type) {
                case "LOCAL" -> new LocalTrack(mediaOrPath, title, artist, album, durationMillis);
                case "RADIO" -> new RadioStationTrack(
                        stationUuid, title, countryCode, codec, bitrate, tags, artworkUri, mediaOrPath);
                default -> new RemoteTrack(id, title, artist, album, artworkUri, mediaOrPath,
                        durationMillis, sourceLabel, licenseLabel);
            };
        }
    }

    public record PersistedPlayerState(
            List<TrackEntry> queue,
            int currentIndex,
            long positionMillis,
            double volume,
            boolean muted,
            boolean shuffle,
            RepeatMode repeatMode,
            boolean eqEnabled,
            EqPreset eqPreset,
            double[] eqBands) {

        public static PersistedPlayerState defaults() {
            return new PersistedPlayerState(
                    List.of(),
                    -1,
                    0L,
                    0.75,
                    false,
                    false,
                    RepeatMode.OFF,
                    true,
                    EqPreset.FLAT,
                    EqPreset.FLAT.copyGains());
        }
    }

    private final Vault vault;
    private final com.daypulse.data.JsonStore jsonStore;
    private final Path stateFile;

    public PlayerStateStore(Vault vault, com.daypulse.data.JsonStore jsonStore) {
        this.vault = vault;
        this.jsonStore = jsonStore;
        this.stateFile = vault.getRoot().resolve("player-state.json");
    }

    public PersistedPlayerState load() {
        return vault.readOrDefault(stateFile, PersistedPlayerState.class, PersistedPlayerState.defaults());
    }

    public void save(PersistedPlayerState state) {
        try {
            jsonStore.write(stateFile, state);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Unable to persist player-state.json", ex);
        }
    }

    public static List<Track> restoreTracks(List<TrackEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        List<Track> list = new ArrayList<>(entries.size());
        for (TrackEntry entry : entries) {
            if (entry != null && entry.mediaOrPath() != null && !entry.mediaOrPath().isBlank()) {
                list.add(entry.toTrack());
            }
        }
        return list;
    }
}
