package com.daypulse.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;
import com.daypulse.model.StationSort;

/**
 * Validates playable codecs, enforces HTTPS / minimum bitrate filters,
 * deduplicates mirror streams, and applies sorting rules uniformly across all station sources.
 */
public final class StationFilter {

    /**
     * Containers/codecs documented as supported by {@code javafx.scene.media.Media}.
     */
    public static final Set<String> PLAYABLE_CODECS = Set.of(
            "MP3", "AAC", "AAC+", "MP4", "M4A", "WAV", "HLS");

    private StationFilter() {
    }

    public static boolean isPlayableCodec(String codec, int hlsFlag) {
        if (hlsFlag == 1) {
            return true;
        }
        if (codec == null || codec.isBlank()) {
            return false;
        }
        return PLAYABLE_CODECS.contains(codec.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isPlayableHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    /**
     * Filters raw stations by codec, HTTP/HTTPS validity, query criteria, deduplicates
     * equivalent stream endpoints (retaining the higher-quality/higher-vote entry),
     * and sorts according to {@link StationQuery#sort()}.
     */
    public static List<Station> apply(List<Station> input, StationQuery query) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        StationQuery q = query;
        if (q == null) {
            q = StationQuery.all(false);
        }

        Map<String, Station> byStreamKey = new LinkedHashMap<>();
        Map<String, Station> byNameHost = new LinkedHashMap<>();
        Map<String, Station> byUuid = new LinkedHashMap<>();

        for (Station s : input) {
            if (s == null) {
                continue;
            }
            String streamUrl = s.effectiveStreamUrl();
            if (!isPlayableHttpUrl(streamUrl)) {
                continue;
            }
            int hls = 0;
            if ("HLS".equalsIgnoreCase(s.codec()) || streamUrl.toLowerCase(Locale.ROOT).contains(".m3u8")) {
                hls = 1;
            }
            if (!isPlayableCodec(s.codec(), hls)) {
                continue;
            }
            if (q.httpsOnly() && !s.https()) {
                continue;
            }
            if (q.minBitrate() > 0 && s.bitrate() < q.minBitrate()) {
                continue;
            }
            if (!matchesQueryFilters(s, q)) {
                continue;
            }

            if (!s.uuid().isBlank() && byUuid.containsKey(s.uuid())) {
                Station prev = byUuid.get(s.uuid());
                Station chosen = pickBetter(prev, s);
                byUuid.put(s.uuid(), chosen);
                byStreamKey.put(chosen.canonicalStreamKey(), chosen);
                continue;
            }

            String nameHostKey = nameHostKey(s);
            if (!nameHostKey.isBlank() && byNameHost.containsKey(nameHostKey)) {
                Station prev = byNameHost.get(nameHostKey);
                Station chosen = pickBetter(prev, s);
                byStreamKey.remove(prev.canonicalStreamKey());
                byNameHost.put(nameHostKey, chosen);
                byStreamKey.put(chosen.canonicalStreamKey(), chosen);
                if (!chosen.uuid().isBlank()) {
                    byUuid.put(chosen.uuid(), chosen);
                }
                continue;
            }

            String streamKey = s.canonicalStreamKey();
            Station existing = byStreamKey.get(streamKey);
            Station chosen = s;
            if (existing != null) {
                chosen = pickBetter(existing, s);
            }
            byStreamKey.put(streamKey, chosen);
            if (!nameHostKey.isBlank()) {
                byNameHost.put(nameHostKey, chosen);
            }
            if (!chosen.uuid().isBlank()) {
                byUuid.put(chosen.uuid(), chosen);
            }
        }

        List<Station> result = new ArrayList<>(byStreamKey.values());
        result.sort(comparatorFor(q.sort()));
        if (result.size() > q.limit()) {
            return List.copyOf(result.subList(0, q.limit()));
        }
        return List.copyOf(result);
    }

    private static boolean matchesQueryFilters(Station s, StationQuery q) {
        if (!q.searchText().isBlank()) {
            String needle = q.searchText().toLowerCase(Locale.ROOT);
            boolean hit = s.name().toLowerCase(Locale.ROOT).contains(needle)
                    || s.tags().toLowerCase(Locale.ROOT).contains(needle)
                    || s.country().toLowerCase(Locale.ROOT).contains(needle)
                    || s.language().toLowerCase(Locale.ROOT).contains(needle);
            if (!hit) {
                return false;
            }
        }
        if (!q.tag().isBlank() && !s.matchesTag(q.tag())) {
            return false;
        }
        if (!q.country().isBlank()) {
            String targetCountry = q.country().toLowerCase(Locale.ROOT);
            String stCountry = s.country().toLowerCase(Locale.ROOT);
            boolean bdAlias = ("bd".equals(targetCountry) || "bangladesh".equals(targetCountry))
                    && (stCountry.contains("bangladesh") || "bd".equals(stCountry));
            if (!bdAlias && !stCountry.contains(targetCountry)) {
                return false;
            }
        }
        if (!q.language().isBlank()) {
            String targetLang = q.language().toLowerCase(Locale.ROOT);
            if (!s.language().toLowerCase(Locale.ROOT).contains(targetLang)) {
                return false;
            }
        }
        return true;
    }

    private static Station pickBetter(Station a, Station b) {
        if (a.https() != b.https()) {
            if (b.https()) {
                return b;
            }
            return a;
        }
        if (b.votes() != a.votes()) {
            if (b.votes() > a.votes()) {
                return b;
            }
            return a;
        }
        if (b.bitrate() != a.bitrate()) {
            if (b.bitrate() > a.bitrate()) {
                return b;
            }
            return a;
        }
        if (b.favicon().length() > a.favicon().length()) {
            return b;
        }
        return a;
    }

    private static String nameHostKey(Station s) {
        try {
            java.net.URI u = java.net.URI.create(s.effectiveStreamUrl());
            if (u.getHost() == null) {
                return "";
            }
            return s.name().toLowerCase(Locale.ROOT) + "@" + u.getHost().toLowerCase(Locale.ROOT) + ":" + u.getPort();
        } catch (Exception ex) {
            return "";
        }
    }

    private static Comparator<Station> comparatorFor(StationSort sort) {
        if (sort == StationSort.BITRATE) {
            return new Comparator<Station>() {
                @Override
                public int compare(Station a, Station b) {
                    int cmp = Integer.compare(b.bitrate(), a.bitrate());
                    if (cmp != 0) {
                        return cmp;
                    }
                    cmp = Integer.compare(b.votes(), a.votes());
                    if (cmp != 0) {
                        return cmp;
                    }
                    return a.name().compareToIgnoreCase(b.name());
                }
            };
        }
        return new Comparator<Station>() {
            @Override
            public int compare(Station a, Station b) {
                int cmp = Integer.compare(b.votes(), a.votes());
                if (cmp != 0) {
                    return cmp;
                }
                cmp = Integer.compare(b.bitrate(), a.bitrate());
                if (cmp != 0) {
                    return cmp;
                }
                return a.name().compareToIgnoreCase(b.name());
            }
        };
    }
}
