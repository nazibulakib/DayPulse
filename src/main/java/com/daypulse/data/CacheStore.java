package com.daypulse.data;

import com.daypulse.util.VaultException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Generic disk-backed TTL cache stored under {@code ~/.daypulse/cache/<namespace>/}.
 * Supports both strict fresh lookups and stale fallbacks for offline resilience.
 *
 * @param <T> cached value type
 */
public class CacheStore<T> {

    private static final Logger LOG = Logger.getLogger(CacheStore.class.getName());

    private final Path namespaceDir;
    private final Path quarantineDir;
    private final Type entryType;
    private final JsonStore jsonStore;
    private final Clock clock;

    public CacheStore(Path cacheRoot, String namespace, Type valueType, JsonStore jsonStore, Clock clock) {
        this.namespaceDir = cacheRoot.resolve(namespace);
        this.quarantineDir = cacheRoot.getParent() != null
                ? cacheRoot.getParent().resolve("quarantine")
                : cacheRoot.resolve("quarantine");
        this.entryType = TypeToken.getParameterized(CacheEntry.class, valueType).getType();
        this.jsonStore = jsonStore;
        this.clock = clock;
    }

    public void put(String key, T value, Duration ttl) throws VaultException {
        Instant now = clock.instant();
        CacheEntry<T> entry = new CacheEntry<>(value, now, now.plus(ttl));
        jsonStore.write(fileFor(key), entry);
    }

    public Optional<CacheEntry<T>> getIfFresh(String key) {
        Optional<CacheEntry<T>> existing = getStale(key);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return existing.get().isFreshAt(now) ? existing : Optional.empty();
    }

    public Optional<CacheEntry<T>> getStale(String key) {
        Path file = fileFor(key);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            CacheEntry<T> entry = jsonStore.read(file, entryType);
            if (entry.value() == null) {
                AtomicFiles.quarantine(file, quarantineDir, clock);
                return Optional.empty();
            }
            return Optional.of(entry);
        } catch (VaultException ex) {
            LOG.warning("Corrupt cache entry for key '" + key + "': " + ex.getMessage());
            AtomicFiles.quarantine(file, quarantineDir, clock);
            return Optional.empty();
        }
    }

    public void remove(String key) {
        try {
            Files.deleteIfExists(fileFor(key));
        } catch (IOException ex) {
            LOG.warning("Unable to delete cache entry " + key + ": " + ex.getMessage());
        }
    }

    public int clearAll() {
        if (!Files.isDirectory(namespaceDir)) {
            return 0;
        }
        int removed = 0;
        try (Stream<Path> files = Files.list(namespaceDir)) {
            for (Path path : files.toList()) {
                if (Files.isRegularFile(path) && Files.deleteIfExists(path)) {
                    removed++;
                }
            }
        } catch (IOException ex) {
            LOG.warning("Failed clearing cache directory " + namespaceDir + ": " + ex.getMessage());
        }
        return removed;
    }

    private Path fileFor(String key) {
        return namespaceDir.resolve(hashKey(key) + ".json");
    }

    private static String hashKey(String key) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
