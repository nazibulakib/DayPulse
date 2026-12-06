package com.daypulse.sound;

import java.net.URI;
import java.util.Locale;

/**
 * Immutable live internet radio station model adapted from Radio Browser or curated JSON.
 */
public record Station(
        String uuid,
        String name,
        String url,
        String resolvedUrl,
        String favicon,
        String country,
        String language,
        String tags,
        String codec,
        int bitrate,
        int votes,
        boolean https) {

    public Station {
        uuid = safe(uuid);
        name = safe(name).isBlank() ? "Untitled Station" : name.trim();
        url = safe(url);
        resolvedUrl = safe(resolvedUrl);
        favicon = safe(favicon);
        country = safe(country);
        language = safe(language);
        tags = safe(tags);
        codec = safe(codec).toUpperCase(Locale.ROOT);
        bitrate = Math.max(0, bitrate);
        votes = Math.max(0, votes);
        https = https || effectiveStreamUrl(resolvedUrl, url).toLowerCase(Locale.ROOT).startsWith("https://");
    }

    /**
     * Returns the direct stream URI handed to JavaFX {@code MediaPlayer}.
     */
    public String effectiveStreamUrl() {
        return effectiveStreamUrl(resolvedUrl, url);
    }

    private static String effectiveStreamUrl(String resolved, String raw) {
        if (resolved != null && !resolved.isBlank()) {
            return resolved.trim();
        }
        return raw == null ? "" : raw.trim();
    }

    /**
     * Canonical stream identity key used for deduplicating mirror/re-listed stations.
     */
    public String canonicalStreamKey() {
        String raw = effectiveStreamUrl();
        try {
            URI uri = URI.create(raw);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("/+$", "");
            int port = uri.getPort();
            String portPart = port > 0 ? ":" + port : "";
            if (!host.isBlank()) {
                return host + portPart + path;
            }
        } catch (Exception ignored) {
            // Fall back to normalized raw string below.
        }
        return raw.toLowerCase(Locale.ROOT);
    }

    /**
     * Deterministic simulated FM dial frequency between 88.1 and 107.9 MHz for tuning dial animation.
     */
    public double dialFrequencyMhz() {
        String seed = !uuid.isBlank() ? uuid : effectiveStreamUrl();
        int step = Math.floorMod(seed.hashCode(), 100);
        return 88.1 + step * 0.2;
    }

    public boolean matchesTag(String wantedTag) {
        if (wantedTag == null || wantedTag.isBlank()) {
            return true;
        }
        String needle = wantedTag.trim().toLowerCase(Locale.ROOT);
        return tags.toLowerCase(Locale.ROOT).contains(needle)
                || name.toLowerCase(Locale.ROOT).contains(needle);
    }

    public String subtitle() {
        StringBuilder sb = new StringBuilder();
        if (!country.isBlank()) {
            sb.append(country);
        }
        if (!language.isBlank()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(language);
        }
        if (!codec.isBlank()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(codec);
        }
        if (bitrate > 0) {
            sb.append(" ").append(bitrate).append("k");
        }
        return sb.isEmpty() ? "Live Internet Radio" : sb.toString();
    }

    public String badgeSummary() {
        String proto = https ? "HTTPS" : "HTTP";
        String c = codec.isBlank() ? "STREAM" : codec;
        return bitrate > 0 ? (c + " " + bitrate + "kbps · " + proto) : (c + " · " + proto);
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
