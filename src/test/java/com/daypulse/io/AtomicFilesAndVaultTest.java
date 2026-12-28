package com.daypulse.io;

import com.daypulse.model.CityLocation;
import com.daypulse.model.DailyRecord;
import com.daypulse.model.Settings;
import com.daypulse.model.StreakState;
import com.daypulse.model.TemperatureUnit;
import com.daypulse.model.ThemePreference;
import com.daypulse.model.TimeFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
                160,  // clamped to 130
                true,
                false,
                true);

        vault.saveSettings(custom);
        Settings loaded = vault.loadSettings();

        assertEquals("Akib", loaded.userName());
        assertEquals(TemperatureUnit.FAHRENHEIT, loaded.temperatureUnit());
        assertEquals(130, loaded.textScalePercent());
        assertTrue(loaded.reduceMotion());
        assertTrue(loaded.onboardingCompleted());
        assertEquals(18.0, loaded.comfortMinC());
        assertEquals(27.0, loaded.comfortMaxC());

        Settings withComfort = custom.withComfortRange(2.0, 2.5);
        vault.saveSettings(withComfort);
        Settings sanitizedComfort = vault.loadSettings();
        assertEquals(5.0, sanitizedComfort.comfortMinC());
        assertEquals(7.0, sanitizedComfort.comfortMaxC());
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
        assertNull(cache.getStale("dhaka"));
        assertEquals("Tester", vault.loadSettings().userName());
    }
}
