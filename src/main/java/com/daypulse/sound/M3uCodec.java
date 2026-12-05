package com.daypulse.sound;

import com.daypulse.util.VaultException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Extended M3U playlist codec using {@link BufferedReader}, {@link BufferedWriter}, and {@link java.nio.file.Path}.
 * Supports both local files ({@link LocalTrack}) and {@code http(s)://} streams ({@link RemoteTrack}).
 */
public final class M3uCodec {

    private static final String HEADER = "#EXTM3U";
    private static final String EXTINF_PREFIX = "#EXTINF:";

    private M3uCodec() {
    }

    /**
     * Writes an extended M3U playlist file using UTF-8 buffered I/O.
     */
    public static void write(Path destination, String playlistTitle, List<Track> tracks) throws VaultException {
        try {
            Path parent = destination.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8)) {
                writer.write(HEADER);
                writer.newLine();
                if (playlistTitle != null && !playlistTitle.isBlank()) {
                    writer.write("#PLAYLIST:" + sanitizeLine(playlistTitle));
                    writer.newLine();
                }
                if (tracks != null) {
                    for (Track track : tracks) {
                        if (track == null) {
                            continue;
                        }
                        long seconds = track.isLiveStream() || track.getDurationMillis() <= 0
                                ? -1L
                                : Math.max(1L, Math.round(track.getDurationMillis() / 1000.0));
                        String label = buildDisplayLabel(track);
                        writer.write(EXTINF_PREFIX + seconds + "," + label);
                        writer.newLine();
                        String location = (track instanceof LocalTrack lt)
                                ? lt.getFilePath()
                                : track.getMediaUri();
                        writer.write(location);
                        writer.newLine();
                    }
                }
            }
        } catch (IOException ex) {
            throw new VaultException("Failed writing M3U playlist to " + destination + ": " + ex.getMessage(), ex);
        }
    }

    /**
     * Parses an M3U/M3U8 playlist file into domain {@link Track} objects.
     */
    public static List<Track> read(Path source) throws VaultException {
        if (source == null || !Files.isRegularFile(source)) {
            throw new VaultException("M3U file does not exist: " + source);
        }
        Path baseDir = source.toAbsolutePath().getParent();
        List<Track> parsed = new ArrayList<>();
        String pendingArtist = "Unknown Artist";
        String pendingTitle = null;
        long pendingDurationMs = -1L;

        try (BufferedReader reader = Files.newBufferedReader(source, StandardCharsets.UTF_8)) {
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("\uFEFF")) {
                    line = line.substring(1).trim();
                }
                if (line.startsWith(EXTINF_PREFIX)) {
                    ExtInfMeta meta = parseExtInf(line.substring(EXTINF_PREFIX.length()));
                    pendingDurationMs = meta.durationMillis();
                    pendingArtist = meta.artist();
                    pendingTitle = meta.title();
                    continue;
                }
                if (line.startsWith("#")) {
                    continue;
                }

                Track track = buildTrack(line, baseDir, pendingTitle, pendingArtist, pendingDurationMs);
                if (track != null) {
                    parsed.add(track);
                }
                pendingArtist = "Unknown Artist";
                pendingTitle = null;
                pendingDurationMs = -1L;
            }
        } catch (IOException ex) {
            throw new VaultException("Failed reading M3U playlist from " + source + ": " + ex.getMessage(), ex);
        }
        return List.copyOf(parsed);
    }

    private record ExtInfMeta(long durationMillis, String artist, String title) {
    }

    private static ExtInfMeta parseExtInf(String payload) {
        int comma = payload.indexOf(',');
        long durationMs = -1L;
        String label = payload.trim();
        if (comma >= 0) {
            String durPart = payload.substring(0, comma).trim();
            int space = durPart.indexOf(' ');
            if (space > 0) {
                durPart = durPart.substring(0, space);
            }
            try {
                long secs = Long.parseLong(durPart);
                if (secs > 0) {
                    durationMs = secs * 1000L;
                }
            } catch (NumberFormatException ignored) {
                durationMs = -1L;
            }
            label = payload.substring(comma + 1).trim();
        }
        int dash = label.indexOf(" - ");
        if (dash > 0) {
            String artist = label.substring(0, dash).trim();
            String title = label.substring(dash + 3).trim();
            return new ExtInfMeta(durationMs, artist.isBlank() ? "Unknown Artist" : artist, title);
        }
        return new ExtInfMeta(durationMs, "Unknown Artist", label.isBlank() ? null : label);
    }

    private static Track buildTrack(
            String location,
            Path baseDir,
            String pendingTitle,
            String pendingArtist,
            long pendingDurationMs) {
        String lower = location.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            String fallbackTitle = pendingTitle != null ? pendingTitle : extractUrlName(location);
            return new RemoteTrack(
                    "m3u:" + Integer.toHexString(location.hashCode()),
                    fallbackTitle,
                    pendingArtist,
                    "Imported M3U",
                    "",
                    location,
                    pendingDurationMs,
                    "M3U",
                    pendingDurationMs <= 0 ? "Stream" : "External URL");
        }

        Path resolved;
        if (lower.startsWith("file://")) {
            try {
                resolved = Path.of(URI.create(location));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        } else {
            Path p = Path.of(location);
            resolved = p.isAbsolute() || baseDir == null ? p : baseDir.resolve(p).normalize();
        }
        String fileName = resolved.getFileName() != null ? resolved.getFileName().toString() : location;
        String fallbackTitle = pendingTitle != null ? pendingTitle : stripExtension(fileName);
        return new LocalTrack(
                resolved.toAbsolutePath().toString(),
                fallbackTitle,
                pendingArtist,
                "Imported M3U",
                pendingDurationMs);
    }

    private static String buildDisplayLabel(Track track) {
        String artist = sanitizeLine(track.getArtist());
        String title = sanitizeLine(track.getTitle());
        if (artist.isBlank() || "Unknown Artist".equals(artist)) {
            return title;
        }
        return artist + " - " + title;
    }

    private static String sanitizeLine(String value) {
        return value == null ? "" : value.replace("\r", " ").replace("\n", " ").trim();
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String extractUrlName(String url) {
        int slash = url.lastIndexOf('/');
        String tail = slash >= 0 && slash < url.length() - 1 ? url.substring(slash + 1) : url;
        int q = tail.indexOf('?');
        return q > 0 ? tail.substring(0, q) : tail;
    }
}
