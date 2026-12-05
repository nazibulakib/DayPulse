package com.daypulse.sound;

import com.daypulse.data.AtomicFiles;
import com.daypulse.data.Vault;
import com.daypulse.net.HttpGateway;
import com.daypulse.net.JdkHttpGateway;
import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;
import com.daypulse.util.VaultException;
import javafx.scene.image.Image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Disk-backed artwork thumbnail cache under {@code ~/.daypulse/cache/artwork/} with a 7-day TTL.
 * Stores metadata and thumbnail image bytes ONLY — never caches remote audio streams.
 */
public class ArtworkCache {

    public record ArtworkMeta(String url, Instant cachedAt, Instant expiresAt) {
    }

    private static final Logger LOG = Logger.getLogger(ArtworkCache.class.getName());
    public static final Duration DEFAULT_TTL = Duration.ofDays(7);
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    private final HttpGateway http;
    private final Vault vault;
    private final Path artworkDir;
    private final Clock clock;

    public ArtworkCache(HttpGateway http, Vault vault) {
        this.http = http;
        this.vault = vault;
        this.artworkDir = vault.getCacheDir().resolve("artwork");
        this.clock = vault.getClock();
    }

    /**
     * Fetches image bytes from local 7-day cache if fresh, otherwise downloads bounded thumbnail
     * bytes via {@link HttpGateway} and caches them atomically. Never blocks the FX thread.
     */
    public Optional<byte[]> fetchBytes(String artworkUrl) {
        if (artworkUrl == null || artworkUrl.isBlank()) {
            return Optional.empty();
        }
        try {
            JdkHttpGateway.validateHttpUri(artworkUrl);
        } catch (ParseFailedException ex) {
            return Optional.empty();
        }

        String hash = sha256(artworkUrl.trim());
        Path imgFile = artworkDir.resolve(hash + ".img");
        Path metaFile = artworkDir.resolve(hash + ".json");

        Optional<byte[]> fresh = readIfFresh(imgFile, metaFile);
        if (fresh.isPresent()) {
            return fresh;
        }

        if (http == null || http.isSimulatedOffline()) {
            return readBytesQuietly(imgFile);
        }

        try {
            byte[] downloaded = http.getBytes(artworkUrl.trim());
            if (!isValidImagePayload(downloaded)) {
                return Optional.empty();
            }
            store(imgFile, metaFile, artworkUrl.trim(), downloaded);
            return Optional.of(downloaded);
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            LOG.log(Level.FINE, "Artwork download skipped (" + ex.getMessage() + ")", ex);
            return readBytesQuietly(imgFile);
        }
    }

    /**
     * Loads a JavaFX {@link Image} scaled to thumbnail bounds (should be called off the FX thread).
     */
    public Optional<Image> loadThumbnail(String artworkUrl, double targetSize) {
        Optional<byte[]> bytes = fetchBytes(artworkUrl);
        if (bytes.isEmpty()) {
            return Optional.empty();
        }
        Image image = new Image(new ByteArrayInputStream(bytes.get()), targetSize, targetSize, true, true);
        return image.isError() ? Optional.empty() : Optional.of(image);
    }

    private Optional<byte[]> readIfFresh(Path imgFile, Path metaFile) {
        if (!Files.isRegularFile(imgFile) || !Files.isRegularFile(metaFile)) {
            return Optional.empty();
        }
        try {
            ArtworkMeta meta = vault.getJsonStore().read(metaFile, ArtworkMeta.class);
            if (meta != null && meta.expiresAt() != null && clock.instant().isBefore(meta.expiresAt())) {
                return readBytesQuietly(imgFile);
            }
        } catch (VaultException ex) {
            AtomicFiles.quarantine(metaFile, vault.getQuarantineDir(), clock);
        }
        return Optional.empty();
    }

    private void store(Path imgFile, Path metaFile, String url, byte[] data) {
        try {
            Files.createDirectories(artworkDir);
            Path tmp = artworkDir.resolve(imgFile.getFileName() + ".tmp");
            Files.write(tmp, data);
            Files.move(tmp, imgFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Instant now = clock.instant();
            vault.getJsonStore().write(metaFile, new ArtworkMeta(url, now, now.plus(DEFAULT_TTL)));
        } catch (IOException | VaultException ex) {
            LOG.log(Level.FINE, "Failed saving cached artwork: " + ex.getMessage(), ex);
        }
    }

    private Optional<byte[]> readBytesQuietly(Path imgFile) {
        if (!Files.isRegularFile(imgFile)) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Files.readAllBytes(imgFile);
            return bytes.length > 0 ? Optional.of(bytes) : Optional.empty();
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    private static boolean isValidImagePayload(byte[] data) {
        if (data == null || data.length == 0 || data.length > MAX_IMAGE_BYTES) {
            return false;
        }
        String head = new String(data, 0, Math.min(32, data.length), StandardCharsets.UTF_8)
                .trim()
                .toLowerCase(java.util.Locale.ROOT);
        return !(head.startsWith("<html") || head.startsWith("<!doctype"));
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
