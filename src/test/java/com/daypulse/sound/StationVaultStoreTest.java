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
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class StationVaultStoreTest {

    @TempDir
    Path tempDir;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);

    private static Station station(int idx) {
        return new Station(
                "uuid-" + idx,
                "Station " + idx,
                "https://stream" + idx + ".example.org/live.mp3",
                "https://stream" + idx + ".example.org/live.mp3",
                "",
                "BD",
                "bengali",
                "chill",
                "MP3",
                128,
                100 + idx,
                true);
    }

    @Test
    void persistsFavoritesSixPresetsAndLastTwentyHistoryAcrossRestarts() throws Exception {
        Vault vault = new Vault(tempDir, new JsonStore(), fixedClock);
        StationVaultStore store = new StationVaultStore(vault);

        // Favorite 8 stations -> presets stay capped at 6 slots from favorites
        for (int i = 1; i <= 8; i++) {
            assertTrue(store.toggleFavorite(station(i)));
        }
        assertEquals(8, store.getFavorites().size());
        assertEquals(6, store.getPresets().size());
        assertEquals("Station 8", store.getPresetSlot(1).orElseThrow().name());
        assertEquals("Station 3", store.getPresetSlot(6).orElseThrow().name());

        // Toggle off favorite updates presets cleanly
        assertFalse(store.toggleFavorite(station(8)));
        assertEquals(7, store.getFavorites().size());

        // Tune 25 stations -> history keeps latest 20 deduplicated
        for (int i = 1; i <= 25; i++) {
            store.recordHistory(station(i));
        }
        store.recordHistory(station(5)); // moves Station 5 to front
        List<Station> history = store.getHistory();
        assertEquals(20, history.size());
        assertEquals("Station 5", history.get(0).name());

        // Fresh store instance reloads exact state from disk
        StationVaultStore reloaded = new StationVaultStore(new Vault(tempDir, new JsonStore(), fixedClock));
        assertEquals(7, reloaded.getFavorites().size());
        assertEquals(6, reloaded.getPresets().size());
        assertEquals(20, reloaded.getHistory().size());
        assertEquals("Station 5", reloaded.getHistory().get(0).name());
    }

    @Test
    void quarantinesCorruptFavoritesWithoutCrashing() throws Exception {
        Vault vault = new Vault(tempDir, new JsonStore(), fixedClock);
        Files.writeString(tempDir.resolve("radio-favorites.json"), "{corrupt-json");

        StationVaultStore store = new StationVaultStore(vault);
        assertTrue(store.getFavorites().isEmpty());
        try (Stream<Path> q = Files.list(vault.getQuarantineDir())) {
            assertEquals(1, q.count());
        }
    }
}
