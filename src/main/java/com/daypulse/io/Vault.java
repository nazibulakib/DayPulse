package com.daypulse.io;

import com.daypulse.model.DailyRecord;
import com.daypulse.model.Settings;
import com.daypulse.model.StreakState;
import com.daypulse.exception.VaultException;
import com.daypulse.model.StudyTaskRecord;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.logging.Logger;

/**
 * File I/O facade managing all local user data under {@code ~/.daypulse/}:
 * settings, daily records, streaks, TTL caches, radio favorites/presets/history, and logs.
 */
public class Vault {

    private static final Logger LOG = Logger.getLogger(Vault.class.getName());

    private final Path root;
    private final Path cacheDir;
    private final Path dailyDir;
    private final Path logsDir;
    private final Path quarantineDir;
    private final JsonStore jsonStore;
    private final Clock clock;

    public Vault(Path root, JsonStore jsonStore, Clock clock) {
        this.root = root;
        this.cacheDir = root.resolve("cache");
        this.dailyDir = root.resolve("daily");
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

    public List<StudyTaskRecord> loadStudyTasks() {
        Path file = root.resolve("study-tasks.json");
        Type listType = TypeToken.getParameterized(List.class, StudyTaskRecord.class).getType();
        List<StudyTaskRecord> loaded = readOrDefault(file, listType, List.of());
        if (loaded == null) {
            return List.of();
        }
        return List.copyOf(loaded);
    }

    public void saveStudyTasks(List<StudyTaskRecord> tasks) throws VaultException {
        Path file = root.resolve("study-tasks.json");
        List<StudyTaskRecord> toSave = tasks;
        if (toSave == null) {
            toSave = List.of();
        }
        jsonStore.write(file, toSave);
    }

    /**
     * Deletes all cached files across all namespaces without disturbing user settings or records.
     */
    public int clearAllCaches() {
        if (!Files.isDirectory(cacheDir)) {
            return 0;
        }
        try {
            return deleteRegularFilesRecursively(cacheDir);
        } catch (IOException ex) {
            LOG.warning("Failed clearing cache folder: " + ex.getMessage());
            return 0;
        }
    }

    private static int deleteRegularFilesRecursively(Path dir) throws IOException {
        int deleted = 0;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            for (Path path : entries) {
                if (Files.isDirectory(path)) {
                    deleted += deleteRegularFilesRecursively(path);
                } else if (Files.isRegularFile(path) && Files.deleteIfExists(path)) {
                    deleted++;
                }
            }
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
            Files.createDirectories(logsDir);
            Files.createDirectories(quarantineDir);
        } catch (IOException ex) {
            LOG.warning("Could not initialize vault directories under " + root + ": " + ex.getMessage());
        }
    }
}
