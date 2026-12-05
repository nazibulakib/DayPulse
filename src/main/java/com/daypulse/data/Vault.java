package com.daypulse.data;

import com.daypulse.core.DailyRecord;
import com.daypulse.core.Settings;
import com.daypulse.core.StreakState;
import com.daypulse.util.VaultException;
import com.daypulse.vitality.DrinkLog;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * File I/O facade managing all local user data under {@code ~/.daypulse/}:
 * settings, daily records, streaks, TTL caches, playlists, favorites, and logs.
 */
public class Vault {

    private static final Logger LOG = Logger.getLogger(Vault.class.getName());

    private final Path root;
    private final Path cacheDir;
    private final Path dailyDir;
    private final Path playlistsDir;
    private final Path logsDir;
    private final Path quarantineDir;
    private final JsonStore jsonStore;
    private final Clock clock;

    public Vault(Path root, JsonStore jsonStore, Clock clock) {
        this.root = root;
        this.cacheDir = root.resolve("cache");
        this.dailyDir = root.resolve("daily");
        this.playlistsDir = root.resolve("playlists");
        this.logsDir = root.resolve("logs");
        this.quarantineDir = root.resolve("quarantine");
        this.jsonStore = jsonStore;
        this.clock = clock;
        ensureLayout();
    }

    public static Path defaultRoot() {
        return Path.of(System.getProperty("user.home"), ".daypulse");
    }

    public Path getRoot() {
        return root;
    }

    public Path getCacheDir() {
        return cacheDir;
    }

    public Path getPlaylistsDir() {
        return playlistsDir;
    }

    public Path getLogsDir() {
        return logsDir;
    }

    public Path getQuarantineDir() {
        return quarantineDir;
    }

    public JsonStore getJsonStore() {
        return jsonStore;
    }

    public Clock getClock() {
        return clock;
    }

    public <T> CacheStore<T> cache(String namespace, Type valueType) {
        return new CacheStore<>(cacheDir, namespace, valueType, jsonStore, clock);
    }

    public Settings loadSettings() {
        return readOrDefault(root.resolve("settings.json"), Settings.class, Settings.defaults()).sanitized();
    }

    public void saveSettings(Settings settings) throws VaultException {
        jsonStore.write(root.resolve("settings.json"), settings.sanitized());
    }

    public StreakState loadStreakState() {
        return readOrDefault(root.resolve("streaks.json"), StreakState.class, StreakState.empty());
    }

    public void saveStreakState(StreakState state) throws VaultException {
        jsonStore.write(root.resolve("streaks.json"), state);
    }

    public DailyRecord loadDailyRecord(LocalDate date) {
        Path file = dailyDir.resolve(date.toString() + ".json");
        return readOrDefault(file, DailyRecord.class, DailyRecord.empty(date));
    }

    public void saveDailyRecord(DailyRecord record) throws VaultException {
        Path file = dailyDir.resolve(record.date().toString() + ".json");
        jsonStore.write(file, record);
    }

    public List<DrinkLog> loadDrinkLogs(LocalDate date) {
        Path file = dailyDir.resolve("drinks-" + date + ".json");
        Type listType = TypeToken.getParameterized(List.class, DrinkLog.class).getType();
        List<DrinkLog> loaded = readOrDefault(file, listType, List.of());
        return loaded != null ? List.copyOf(loaded) : List.of();
    }

    public void saveDrinkLogs(LocalDate date, List<DrinkLog> logs) throws VaultException {
        Path file = dailyDir.resolve("drinks-" + date + ".json");
        jsonStore.write(file, logs != null ? logs : List.of());
    }

    /**
     * Deletes all cached files across all namespaces without disturbing user settings or records.
     */
    public int clearAllCaches() {
        if (!Files.isDirectory(cacheDir)) {
            return 0;
        }
        int deleted = 0;
        try (Stream<Path> walk = Files.walk(cacheDir)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                if (Files.deleteIfExists(path)) {
                    deleted++;
                }
            }
        } catch (IOException ex) {
            LOG.warning("Failed clearing cache folder: " + ex.getMessage());
        }
        return deleted;
    }

    public <T> T readOrDefault(Path file, Type type, T fallback) {
        if (!Files.exists(file)) {
            return fallback;
        }
        try {
            return jsonStore.read(file, type);
        } catch (VaultException ex) {
            LOG.warning("Corrupt vault file " + file.getFileName() + " — quarantining: " + ex.getMessage());
            AtomicFiles.quarantine(file, quarantineDir, clock);
            return fallback;
        }
    }

    private void ensureLayout() {
        try {
            Files.createDirectories(root);
            Files.createDirectories(cacheDir);
            Files.createDirectories(dailyDir);
            Files.createDirectories(playlistsDir);
            Files.createDirectories(logsDir);
            Files.createDirectories(quarantineDir);
        } catch (IOException ex) {
            LOG.warning("Could not initialize vault directories under " + root + ": " + ex.getMessage());
        }
    }
}
