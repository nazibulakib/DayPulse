package com.daypulse.fetcher;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.exception.NetworkUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.interfaces.StationSource;
import com.daypulse.logic.StationFilter;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;
import com.daypulse.model.StationSort;

class RadioBrowserSourceTest {

    @TempDir
    Path tempDir;

    /**
     * In-memory StationSource fake for deterministic testing without network calls.
     */
    private static final class FakeStationSource implements StationSource {
        private final List<Station> catalog;

        FakeStationSource(List<Station> catalog) {
            this.catalog = catalog;
        }

        @Override
        public String getSourceName() {
            return "Fake Station Directory";
        }

        @Override
        public boolean worksOffline() {
            return true;
        }

        @Override
        public List<Station> fetchStations(StationQuery query) {
            return StationFilter.apply(catalog, query);
        }
    }

    @Test
    void parsesRealFixturesAndHandlesMissingOrOddJsonFieldsGracefully() throws Exception {
        String topJson = readFixture("/fixtures/radiobrowser/stations-top.json");
        String bdJson = readFixture("/fixtures/radiobrowser/stations-bd.json");

        List<Station> top = RadioBrowserSource.parseStations(topJson);
        assertFalse(top.isEmpty());
        assertFalse(top.get(0).effectiveStreamUrl().isBlank());

        List<Station> bd = RadioBrowserSource.parseStations(bdJson);
        assertFalse(bd.isEmpty());
        assertTrue(bd.stream().anyMatch(s -> s.country().toLowerCase().contains("bangladesh")
                || "BD".equalsIgnoreCase(s.country())));

        String oddJson = """
                [
                  {
                    "stationuuid": "",
                    "name": "  Minimal Odd Station  ",
                    "url": "https://stream.example.org/radio.mp3",
                    "url_resolved": "",
                    "favicon": null,
                    "country": null,
                    "language": null,
                    "tags": null,
                    "codec": "mp3",
                    "bitrate": "bad-number",
                    "votes": null,
                    "hls": 0
                  },
                  {
                    "stationuuid": "skip-ogg",
                    "name": "Ogg Stream",
                    "url_resolved": "https://stream.example.org/radio.ogg",
                    "codec": "OGG",
                    "hls": 0
                  }
                ]
                """;
        List<Station> parsedOdd = RadioBrowserSource.parseStations(oddJson);
        assertEquals(1, parsedOdd.size());
        Station odd = parsedOdd.get(0);
        assertEquals("Minimal Odd Station", odd.name());
        assertEquals("https://stream.example.org/radio.mp3", odd.effectiveStreamUrl());
        assertEquals(0, odd.bitrate());
        assertEquals(0, odd.votes());
        assertTrue(odd.https());
    }

    @Test
    void filterDeduplicatesMirrorsEnforcesHttpsBitrateCodecsAndSort() {
        List<Station> raw = List.of(
                new Station("1", "Chill Alpha", "https://cdn.example.org/live.mp3/", "https://cdn.example.org/live.mp3",
                        "", "US", "english", "chill", "MP3", 64, 50, true),
                new Station("1", "Chill Alpha Duplicate", "https://cdn.example.org/live.mp3", "https://cdn.example.org/live.mp3",
                        "https://img.example.org/a.png", "US", "english", "chill", "MP3", 128, 200, true),
                new Station("2", "Http Only Radio", "http://plain.example.org/stream", "http://plain.example.org/stream",
                        "", "BD", "bengali", "bangla", "MP3", 192, 999, false),
                new Station("3", "High Bitrate Jazz", "https://jazz.example.org/stream.aac", "https://jazz.example.org/stream.aac",
                        "", "GB", "english", "jazz,chill", "AAC", 320, 80, true),
                new Station("4", "Unsupported Opus", "https://opus.example.org/live", "https://opus.example.org/live",
                        "", "DE", "german", "chill", "OPUS", 128, 500, true));

        FakeStationSource source = new FakeStationSource(raw);

        // HTTPS-only + minBitrate=96 sorted by BITRATE drops HTTP, drops Opus, dedupes "1" keeping 128k/200v
        List<Station> filtered = source.fetchStations(
                new StationQuery("", "", "", "", StationSort.BITRATE, true, 96, 20));
        assertEquals(2, filtered.size());
        assertEquals("High Bitrate Jazz", filtered.get(0).name());
        assertEquals("Chill Alpha Duplicate", filtered.get(1).name());

        // Reject unsupported codecs unless HLS flag=1
        assertTrue(StationFilter.isPlayableCodec("MP3", 0));
        assertTrue(StationFilter.isPlayableCodec("AAC+", 0));
        assertTrue(StationFilter.isPlayableCodec("OGG", 1));
        assertFalse(StationFilter.isPlayableCodec("OGG", 0));
        assertFalse(StationFilter.isPlayableCodec("OPUS", 0));
    }

    @Test
    void adapterUsesDiskCacheFallbackWhenSimulatedOffline() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeHttpGateway fakeHttp = new FakeHttpGateway();
        RadioBrowserSource source = new RadioBrowserSource(fakeHttp, vault);

        String bdJson = readFixture("/fixtures/radiobrowser/stations-bd.json");
        StationQuery bdQuery = new StationQuery("", "", "BD", "", StationSort.VOTES, true, 0, 50);
        String expectedPath = RadioBrowserSource.buildSearchPath(bdQuery);

        fakeHttp.stubOk("https://de1.api.radio-browser.info" + expectedPath, bdJson);
        fakeHttp.stubOk("https://nl1.api.radio-browser.info" + expectedPath, bdJson);
        fakeHttp.stubOk("https://fi1.api.radio-browser.info" + expectedPath, bdJson);

        List<Station> live = source.fetchStations(bdQuery);
        assertFalse(live.isEmpty());

        fakeHttp.setSimulatedOffline(true);
        assertThrows(NetworkUnavailableException.class, () -> fakeHttp.get("https://de1.api.radio-browser.info" + expectedPath));
        List<Station> cached = source.loadCachedOnly(bdQuery);
        assertEquals(live.size(), cached.size());
    }

    private static String readFixture(String path) throws IOException {
        try (InputStream stream = RadioBrowserSourceTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "Missing fixture: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
