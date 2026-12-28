package com.daypulse.io;

import com.daypulse.exception.VaultException;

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
import com.daypulse.model.Station;

/**
 * Extended M3U codec repurposed for exporting and importing favorite internet radio {@link Station}s
 * via UTF-8 {@link BufferedReader}, {@link BufferedWriter}, and {@link Path}.
 */
public final class M3uCodec {

    private static final String HEADER = "#EXTM3U";
    private static final String EXTINF_PREFIX = "#EXTINF:";
    private static final String META_PREFIX = "#EXTDP-META:";

    private M3uCodec() {
    }

    /**
     * Exports favorite radio stations to an extended M3U file.
     */
    public static void write(Path destination, String listTitle, List<Station> stations) throws VaultException {
        try {
            Path parent = destination.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8)) {
                writer.write(HEADER);
                writer.newLine();
                if (listTitle != null && !listTitle.isBlank()) {
                    writer.write("#PLAYLIST:" + sanitizeLine(listTitle));
                    writer.newLine();
                }
                if (stations != null) {
                    for (Station station : stations) {
                        if (station == null || station.effectiveStreamUrl().isBlank()) {
                            continue;
                        }
                        String label = buildDisplayLabel(station);
                        writer.write(EXTINF_PREFIX + "-1," + label);
                        writer.newLine();
                        writer.write(META_PREFIX + encodeMeta(station));
                        writer.newLine();
                        writer.write(station.effectiveStreamUrl());
                        writer.newLine();
                    }
                }
            }
        } catch (IOException ex) {
            throw new VaultException("Failed exporting M3U stations to " + destination + ": " + ex.getMessage(), ex);
        }
    }

    /**
     * Imports radio stations from an M3U or M3U8 file, accepting both DayPulse metadata lines
     * and standard {@code #EXTINF:-1,Station Name} entries with {@code http(s)://} stream URIs.
     */
    public static List<Station> read(Path source) throws VaultException {
        if (source == null || !Files.isRegularFile(source)) {
            throw new VaultException("M3U file does not exist: " + source);
        }
        List<Station> parsed = new ArrayList<>();
        String pendingName = null;
        String pendingCountry = "";
        MetaFields pendingMeta = null;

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
                    ExtInfMeta ext = parseExtInf(line.substring(EXTINF_PREFIX.length()));
                    pendingName = ext.name();
                    pendingCountry = ext.country();
                    continue;
                }
                if (line.startsWith(META_PREFIX)) {
                    pendingMeta = parseMeta(line.substring(META_PREFIX.length()));
                    continue;
                }
                if (line.startsWith("#")) {
                    continue;
                }

                if (isHttpStreamUri(line)) {
                    String name = pendingName;
                    if (name == null || name.isBlank()) {
                        name = inferNameFromUrl(line);
                    }
                    boolean isHttps = line.toLowerCase(Locale.ROOT).startsWith("https://");
                    if (pendingMeta != null) {
                        String country = pendingCountry;
                        if (!pendingMeta.country().isBlank()) {
                            country = pendingMeta.country();
                        }
                        String codec = "MP3";
                        if (!pendingMeta.codec().isBlank()) {
                            codec = pendingMeta.codec();
                        }
                        parsed.add(new Station(
                                pendingMeta.uuid(),
                                name,
                                line,
                                line,
                                pendingMeta.favicon(),
                                country,
                                pendingMeta.language(),
                                pendingMeta.tags(),
                                codec,
                                pendingMeta.bitrate(),
                                pendingMeta.votes(),
                                isHttps));
                    } else {
                        String codec = "MP3";
                        if (line.toLowerCase(Locale.ROOT).contains(".m3u8")) {
                            codec = "HLS";
                        }
                        parsed.add(new Station(
                                "m3u-" + Math.abs(line.hashCode()),
                                name,
                                line,
                                line,
                                "",
                                pendingCountry,
                                "",
                                "m3u",
                                codec,
                                0,
                                0,
                                isHttps));
                    }
                }
                pendingName = null;
                pendingCountry = "";
                pendingMeta = null;
            }
        } catch (IOException ex) {
            throw new VaultException("Failed reading M3U file " + source + ": " + ex.getMessage(), ex);
        }
        return List.copyOf(parsed);
    }

    private record ExtInfMeta(String name, String country) {
    }

    private record MetaFields(String uuid, String country, String language, String tags, String codec,
                              int bitrate, int votes, String favicon) {
    }

    private static ExtInfMeta parseExtInf(String payload) {
        int comma = payload.indexOf(',');
        String label;
        if (comma >= 0) {
            label = payload.substring(comma + 1).trim();
        } else {
            label = payload.trim();
        }
        int sep = label.indexOf(" — ");
        if (sep > 0) {
            return new ExtInfMeta(label.substring(0, sep).trim(), label.substring(sep + 3).trim());
        }
        return new ExtInfMeta(label, "");
    }

    private static String buildDisplayLabel(Station s) {
        String name = sanitizeLine(s.name());
        if (!s.country().isBlank()) {
            return name + " — " + sanitizeLine(s.country());
        }
        return name;
    }

    private static String encodeMeta(Station s) {
        return String.join("|",
                sanitizeMeta(s.uuid()),
                sanitizeMeta(s.country()),
                sanitizeMeta(s.language()),
                sanitizeMeta(s.tags()),
                sanitizeMeta(s.codec()),
                String.valueOf(s.bitrate()),
                String.valueOf(s.votes()),
                sanitizeMeta(s.favicon()));
    }

    private static MetaFields parseMeta(String raw) {
        String[] parts = raw.split("\\|", -1);
        String uuid = partOrDefault(parts, 0, "");
        String country = partOrDefault(parts, 1, "");
        String lang = partOrDefault(parts, 2, "");
        String tags = partOrDefault(parts, 3, "");
        String codec = partOrDefault(parts, 4, "MP3");
        int bitrate = parseIntSafe(partOrDefault(parts, 5, "0"));
        int votes = parseIntSafe(partOrDefault(parts, 6, "0"));
        String favicon = partOrDefault(parts, 7, "");
        return new MetaFields(uuid, country, lang, tags, codec, bitrate, votes, favicon);
    }

    private static String partOrDefault(String[] parts, int index, String fallback) {
        if (parts.length > index) {
            return parts[index].trim();
        }
        return fallback;
    }

    private static boolean isHttpStreamUri(String raw) {
        try {
            URI u = URI.create(raw);
            String scheme = "";
            if (u.getScheme() != null) {
                scheme = u.getScheme().toLowerCase(Locale.ROOT);
            }
            return ("http".equals(scheme) || "https".equals(scheme)) && u.getHost() != null;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String inferNameFromUrl(String raw) {
        try {
            URI u = URI.create(raw);
            String host = u.getHost();
            if (host != null && !host.isBlank()) {
                return host;
            }
            return "Imported Station";
        } catch (Exception ex) {
            return "Imported Station";
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception ex) {
            return 0;
        }
    }

    private static String sanitizeLine(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static String sanitizeMeta(String text) {
        return sanitizeLine(text).replace('|', ',');
    }
}
