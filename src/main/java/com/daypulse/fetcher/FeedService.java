package com.daypulse.fetcher;

import com.daypulse.model.CacheEntry;
import com.daypulse.io.CacheStore;
import com.daypulse.io.Vault;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.exception.VaultException;
import com.google.gson.reflect.TypeToken;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.model.FeedSourceConfig;
import com.daypulse.model.HeadlineItem;

/**
 * Configurable RSS/Atom headline reader backed by Jsoup's XML parser ({@link Parser#xmlParser()})
 * with 15-minute disk caching in {@link Vault} and graceful offline fallback.
 */
public class FeedService {

    public record FeedCachePayload(List<HeadlineItem> items) {
    }

    private static final Logger LOG = Logger.getLogger(FeedService.class.getName());
    private static final String BUNDLED_FEEDS = "/data/feeds.json";
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    private static final DateTimeFormatter RFC_TWO_DIGIT_YEAR =
            DateTimeFormatter.ofPattern("EEE, dd MMM yy HH:mm:ss Z", Locale.ENGLISH);
    private static final DateTimeFormatter RFC_FOUR_DIGIT_ZONE =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.ENGLISH);

    private final HttpGateway http;
    private final Vault vault;
    private final CacheStore<FeedCachePayload> cacheStore;
    private final Clock clock;

    public FeedService(HttpGateway http, Vault vault) {
        this.http = http;
        this.vault = vault;
        if (vault != null) {
            this.cacheStore = vault.cache("feeds", FeedCachePayload.class);
            this.clock = vault.getClock();
        } else {
            this.cacheStore = null;
            this.clock = Clock.systemUTC();
        }
    }

    public List<FeedSourceConfig> loadFeedConfigs() {
        Type listType = TypeToken.getParameterized(List.class, FeedSourceConfig.class).getType();
        if (vault != null) {
            Path userFeeds = vault.getRoot().resolve("feeds.json");
            if (Files.isRegularFile(userFeeds)) {
                List<FeedSourceConfig> custom = vault.readOrDefault(userFeeds, listType, List.of());
                if (custom != null && !custom.isEmpty()) {
                    return List.copyOf(custom);
                }
            }
        }
        try (InputStream in = FeedService.class.getResourceAsStream(BUNDLED_FEEDS)) {
            if (in != null && vault != null) {
                try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    String json = readAll(reader);
                    List<FeedSourceConfig> parsed = vault.getJsonStore().fromJson(json, listType);
                    if (parsed != null) {
                        return List.copyOf(parsed);
                    }
                    return List.of();
                }
            }
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Failed loading bundled feeds.json: " + ex.getMessage(), ex);
        }
        return List.of();
    }

    public List<HeadlineItem> fetchFeed(FeedSourceConfig feed)
            throws NetworkUnavailableException, ParseFailedException {
        if (feed == null || feed.url() == null || feed.url().isBlank()) {
            return List.of();
        }
        String cacheKey = feed.url();
        if (feed.id() != null && !feed.id().isBlank()) {
            cacheKey = feed.id();
        }
        if (cacheStore != null) {
            CacheEntry<FeedCachePayload> fresh = cacheStore.getIfFresh(cacheKey);
            if (fresh != null) {
                return List.copyOf(fresh.value().items());
            }
        }
        try {
            HttpResponseData response = http.get(feed.url());
            if (!response.isSuccess()) {
                throw new NetworkUnavailableException("Feed HTTP " + response.statusCode() + " from " + feed.name());
            }
            List<HeadlineItem> items = parseXml(response.body(), feed.name(), feed.region(), clock);
            if (cacheStore != null) {
                saveQuietly(cacheKey, items);
            }
            return items;
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            if (cacheStore != null) {
                CacheEntry<FeedCachePayload> stale = cacheStore.getStale(cacheKey);
                if (stale != null) {
                    return List.copyOf(stale.value().items());
                }
            }
            throw ex;
        }
    }

    /**
     * Parses RSS 2.0 or Atom XML cleanly with Jsoup's XML parser ({@link Parser#xmlParser()}).
     */
    public static List<HeadlineItem> parseXml(String xml, String sourceName, String region, Clock clock)
            throws ParseFailedException {
        if (xml == null || xml.isBlank()) {
            throw new ParseFailedException("Feed returned an empty XML document.");
        }
        String trimmedLower = xml.trim().toLowerCase(Locale.ROOT);
        if (trimmedLower.startsWith("<!doctype html") || trimmedLower.startsWith("<html")) {
            throw new ParseFailedException("Feed URL returned HTML instead of RSS/Atom XML.");
        }
        Document doc = Jsoup.parse(xml, "", Parser.xmlParser());
        List<HeadlineItem> items = new ArrayList<>();

        Elements rssItems = doc.select("rss > channel > item, channel > item, item");
        if (!rssItems.isEmpty()) {
            for (Element el : rssItems) {
                HeadlineItem item = parseRssItem(el, sourceName, region, clock);
                if (item != null) {
                    items.add(item);
                }
            }
        } else {
            Elements atomEntries = doc.select("feed > entry, entry");
            for (Element el : atomEntries) {
                HeadlineItem item = parseAtomEntry(el, sourceName, region, clock);
                if (item != null) {
                    items.add(item);
                }
            }
        }

        items.sort(new Comparator<HeadlineItem>() {
            @Override
            public int compare(HeadlineItem a, HeadlineItem b) {
                return b.publishedAt().compareTo(a.publishedAt());
            }
        });
        return List.copyOf(items);
    }

    private static HeadlineItem parseRssItem(Element el, String sourceName, String region, Clock clock) {
        String title = cleanText(textOfFirst(el, "title"));
        String link = textOfFirst(el, "link");
        if (link.isBlank()) {
            link = textOfFirst(el, "guid[isPermaLink=true]");
        }
        if (title.isBlank() || link.isBlank()) {
            return null;
        }
        String summary = truncateSummary(cleanText(textOfFirst(el, "description")));
        String dateRaw = firstNonBlank(textOfFirst(el, "pubDate"), textOfFirst(el, "dc|date"));
        Instant published = parseDateQuietly(dateRaw, clock);
        return new HeadlineItem(title, link, summary, sourceName, region, published);
    }

    private static HeadlineItem parseAtomEntry(Element el, String sourceName, String region, Clock clock) {
        String title = cleanText(textOfFirst(el, "title"));
        Element linkEl = el.selectFirst("link[rel=alternate], link");
        String link = "";
        if (linkEl != null) {
            link = firstNonBlank(linkEl.attr("href"), linkEl.text());
        }
        if (title.isBlank() || link.isBlank()) {
            return null;
        }
        String summary = truncateSummary(cleanText(firstNonBlank(textOfFirst(el, "summary"), textOfFirst(el, "content"))));
        String dateRaw = firstNonBlank(textOfFirst(el, "published"), textOfFirst(el, "updated"));
        Instant published = parseDateQuietly(dateRaw, clock);
        return new HeadlineItem(title, link, summary, sourceName, region, published);
    }

    static Instant parseDateQuietly(String raw, Clock clock) {
        if (raw == null || raw.isBlank()) {
            return clock.instant();
        }
        String clean = raw.replaceAll("\\s+", " ").trim();
        try {
            return ZonedDateTime.parse(clean, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (Exception ignored) {
            // Try 2-digit year & named timezone variants below.
        }
        try {
            return ZonedDateTime.parse(clean, RFC_TWO_DIGIT_YEAR).toInstant();
        } catch (Exception ignored) {
            // Fall through to named zone pattern.
        }
        try {
            return ZonedDateTime.parse(clean, RFC_FOUR_DIGIT_ZONE).toInstant();
        } catch (Exception ignored) {
            // Fall through to ISO-8601.
        }
        try {
            return OffsetDateTime.parse(clean).toInstant();
        } catch (Exception ignored) {
            // Fall through to instant parse.
        }
        try {
            return Instant.parse(clean);
        } catch (Exception ex) {
            return clock.instant();
        }
    }

    private void saveQuietly(String key, List<HeadlineItem> items) {
        try {
            cacheStore.put(key, new FeedCachePayload(items), CACHE_TTL);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Skipping feed cache write: " + ex.getMessage(), ex);
        }
    }

    private static String textOfFirst(Element parent, String css) {
        Element el = parent.selectFirst(css);
        if (el == null) {
            return "";
        }
        return el.text().trim();
    }

    private static String cleanText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return Jsoup.parse(raw).text().replaceAll("\\s+", " ").trim();
    }

    private static String truncateSummary(String s) {
        if (s.length() <= 220) {
            return s;
        }
        return s.substring(0, 217).trim() + "...";
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String readAll(InputStreamReader reader) throws Exception {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[2048];
        int read;
        while ((read = reader.read(buf)) != -1) {
            sb.append(buf, 0, read);
        }
        return sb.toString();
    }
}
