package com.daypulse.data;

import com.daypulse.core.CityLocation;
import com.daypulse.core.DailyRecord;
import com.daypulse.core.Settings;
import com.daypulse.core.StreakState;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemePreference;
import com.daypulse.core.TimeFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class AtomicFilesAndVaultTest {

    @TempDir
    Path tempDir;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void atomicWriteAndReadRoundTrip() throws Exception {
        Path file = tempDir.resolve("nested/sample.txt");
        AtomicFiles.writeAtomic(file, "hello daypulse");
        assertEquals("hello daypulse", AtomicFiles.readString(file));
    }

    @Test
    void settingsPersistAndSanitizeOutOfRangeValues() throws Exception {
        Vault vault = new Vault(tempDir, new JsonStore(), fixedClock);
        Settings custom = new Settings(
                "  Akib ",
                CityLocation.DHAKA,
                TemperatureUnit.FAHRENHEIT,
                TimeFormat.HOUR_24,
                ThemePreference.DARK,
                LocalTime.of(22, 30),
                12.0, // clamped to 8.0
                160,  // clamped to 130
                true,
                false,
                List.of("/tmp/music"),
                true);

        vault.saveSettings(custom);
        Settings loaded = vault.loadSettings();

        assertEquals("Akib", loaded.userName());
        assertEquals(TemperatureUnit.FAHRENHEIT, loaded.temperatureUnit());
        assertEquals(8.0, loaded.caffeineHalfLifeHours());
        assertEquals(130, loaded.textScalePercent());
        assertTrue(loaded.reduceMotion());
        assertTrue(loaded.onboardingCompleted());
        assertEquals(List.of("/tmp/music"), loaded.musicFolders());
    }

    @Test
    void vaultQuarantinesCorruptFilesAndReturnsDefaults() throws Exception {
        Vault vault = new Vault(tempDir, new JsonStore(), fixedClock);
        Files.writeString(tempDir.resolve("settings.json"), "{not valid json!!!");
        Files.writeString(tempDir.resolve("streaks.json"), "corrupt-bytes");
        LocalDate date = LocalDate.of(2026, 12, 5);
        Files.writeString(tempDir.resolve("daily").resolve(date + ".json"), "[]");

        Settings settings = vault.loadSettings();
        StreakState streaks = vault.loadStreakState();
        DailyRecord daily = vault.loadDailyRecord(date);

        assertEquals(Settings.defaults(), settings);
        assertEquals(StreakState.empty(), streaks);
        assertEquals(DailyRecord.empty(date), daily);

        try (Stream<Path> quarantined = Files.list(vault.getQuarantineDir())) {
            assertEquals(3, quarantined.count());
        }
    }

    @Test
    void clearAllCachesRemovesOnlyCacheFiles() throws Exception {
        Vault vault = new Vault(tempDir, new JsonStore(), fixedClock);
        vault.saveSettings(Settings.defaults().withUserName("Tester"));
        CacheStore<String> cache = vault.cache("weather", String.class);
        cache.put("dhaka", "sunny", Duration.ofMinutes(15));

        int removed = vault.clearAllCaches();
        assertEquals(1, removed);
        assertTrue(cache.getStale("dhaka").isEmpty());
        assertEquals("Tester", vault.loadSettings().userName());
    }
}
