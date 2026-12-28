package com.daypulse.io;

import com.daypulse.exception.VaultException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Safe NIO file helpers using buffered UTF-8 streams, atomic temp-file writes,
 * and corruption quarantine so damaged local files never crash DayPulse.
 */
public final class AtomicFiles {

    private static final Logger LOG = Logger.getLogger(AtomicFiles.class.getName());
    private static final DateTimeFormatter STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private AtomicFiles() {
    }

    /**
     * Reads the full UTF-8 contents of {@code path} via {@link BufferedReader}.
     */
    public static String readString(Path path) throws VaultException {
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            return sb.toString();
        } catch (IOException ex) {
            throw new VaultException("Could not read file " + path.getFileName(), ex);
        }
    }

    /**
     * Writes UTF-8 {@code content} to {@code target} atomically via a temporary sibling file.
     */
    public static void writeAtomic(Path target, String content) throws VaultException {
        Path parent = target.getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
            try {
                try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                    writer.write(content);
                }
                moveReplacing(temp, target);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException ex) {
            throw new VaultException("Could not save file " + target.getFileName(), ex);
        }
    }

    /**
     * Moves a corrupt file into {@code quarantineDir} with a timestamp suffix so
     * users keep diagnostic evidence without blocking future app startups.
     */
    public static Path quarantine(Path corruptFile, Path quarantineDir, Clock clock) {
        try {
            Files.createDirectories(quarantineDir);
            String stamp = STAMP_FORMAT.withZone(clock.getZone()).format(clock.instant());
            String baseName = corruptFile.getFileName().toString();
            Path dest = quarantineDir.resolve(baseName + ".corrupt-" + stamp);
            int counter = 1;
            while (Files.exists(dest)) {
                dest = quarantineDir.resolve(baseName + ".corrupt-" + stamp + "-" + counter++);
            }
            Files.move(corruptFile, dest, StandardCopyOption.REPLACE_EXISTING);
            LOG.warning("Quarantined corrupt file to " + dest);
            return dest;
        } catch (IOException ex) {
            LOG.warning("Failed to quarantine corrupt file " + corruptFile + ": " + ex.getMessage());
            return null;
        }
    }

    /**
     * Restricts file permissions to owner read/write (600) on POSIX filesystems.
     */
    public static void restrictToOwner(Path path) {
        try {
            if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE);
                Files.setPosixFilePermissions(path, perms);
            }
        } catch (IOException | UnsupportedOperationException ignored) {
            // Non-POSIX filesystems (for example Windows) ignore POSIX permissions cleanly.
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
