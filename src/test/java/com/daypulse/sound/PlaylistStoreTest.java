package com.daypulse.sound;

import com.daypulse.data.JsonStore;
import com.daypulse.data.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlaylistStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void managesPlaylistCrudAndFavoritesPersistence() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T11:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        PlaylistStore store = new PlaylistStore(vault);

        Track track1 = new LocalTrack("/tmp/a.mp3", "Focus Tune", "Solo", "EP", 120_000L);
        Track track2 = new RemoteTrack("jamendo:42", "River", "Pianist", "Solo Piano",
                "", "https://example.com/river.mp3", 95_000L, "Jamendo", "CC BY 4.0");

        Playlist created = store.createPlaylist("Focus Session");
        assertEquals("Focus Session", created.name());

        store.addTrack(created.id(), track1);
        store.addTrack(created.id(), track2);
        Playlist renamed = store.renamePlaylist(created.id(), "Deep Work");
        assertEquals("Deep Work", renamed.name());
        assertEquals(2, renamed.toTracks().size());

        store.removeTrackAt(created.id(), 0);
        List<Playlist> all = store.listPlaylists();
        assertEquals(1, all.size());
        assertEquals(1, all.get(0).toTracks().size());
        assertEquals("River", all.get(0).toTracks().get(0).getTitle());

        assertFalse(store.isFavorite(track1));
        assertTrue(store.toggleFavorite(track1));
        assertTrue(store.isFavorite(track1));
        assertEquals(1, store.getFavorites().size());
        assertFalse(store.toggleFavorite(track1));
        assertTrue(store.getFavorites().isEmpty());

        store.deletePlaylist(created.id());
        assertTrue(store.listPlaylists().isEmpty());
    }

    @Test
    void quarantinesCorruptPlaylistFilesWithoutCrashing() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T11:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        Files.writeString(vault.getPlaylistsDir().resolve("broken.json"), "{ not-valid-json");

        PlaylistStore store = new PlaylistStore(vault);
        assertTrue(store.listPlaylists().isEmpty());
    }
}
