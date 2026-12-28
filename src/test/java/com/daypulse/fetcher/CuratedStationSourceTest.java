package com.daypulse.fetcher;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;

class CuratedStationSourceTest {

    @Test
    void loadsBundledCuratedCatalogWithBangladeshAndMoodStations() {
        CuratedStationSource source = new CuratedStationSource();
        assertTrue(source.worksOffline());
        assertFalse(source.getVerifiedOn().isBlank());

        List<Station> all = source.getAllBundled();
        assertTrue(all.size() >= 15 && all.size() <= 25,
                "Expected 15-25 curated stations, got " + all.size());

        List<Station> bd = source.fetchStations(StationQuery.forCountry("BD", false));
        assertTrue(bd.size() >= 4, "Expected multiple Bangladesh stations in curated catalog");

        assertFalse(source.fetchStations(StationQuery.ofMoodTag("lofi")).isEmpty());
        assertFalse(source.fetchStations(StationQuery.ofMoodTag("ambient")).isEmpty());
        assertFalse(source.fetchStations(StationQuery.ofMoodTag("chill")).isEmpty());
        assertFalse(source.fetchStations(StationQuery.ofMoodTag("focus")).isEmpty());
    }

    @Test
    void handlesPartialAndMalformedFieldsInCuratedInput() throws Exception {
        String sample = """
                [
                  {
                    "name": "Partial Curated FM",
                    "url": "https://stream.example.org/live.mp3",
                    "codec": "mp3",
                    "bitrate": "invalid",
                    "verifiedOn": "2026-12-05"
                  },
                  {
                    "name": "Missing Url Should Skip",
                    "codec": "MP3"
                  }
                ]
                """;
        var catalog = CuratedStationSource.parseCatalog(
                new ByteArrayInputStream(sample.getBytes(StandardCharsets.UTF_8)));
        assertEquals("2026-12-05", catalog.verifiedOn());
        assertEquals(1, catalog.stations().size());
        assertEquals("Partial Curated FM", catalog.stations().get(0).name());
        assertTrue(catalog.stations().get(0).https());
    }
}
