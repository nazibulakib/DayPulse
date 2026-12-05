package com.daypulse.sound;

import java.util.List;

/**
 * Immutable user playlist persisted in {@code ~/.daypulse/playlists/<id>.json}.
 */
public record Playlist(
        String id,
        String name,
        long updatedEpochMillis,
        List<PlayerStateStore.TrackEntry> entries) {

    public List<Track> toTracks() {
        return PlayerStateStore.restoreTracks(entries);
    }

    public Playlist withName(String nextName, long nowMillis) {
        return new Playlist(id, nextName, nowMillis, entries);
    }

    public Playlist withEntries(List<PlayerStateStore.TrackEntry> nextEntries, long nowMillis) {
        return new Playlist(id, name, nowMillis, List.copyOf(nextEntries));
    }
}
