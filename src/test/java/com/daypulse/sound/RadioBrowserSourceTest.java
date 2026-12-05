package com.daypulse.sound;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RadioBrowserSourceTest {

    @Test
    void parsesRealTopAndBangladeshStationFixturesAndFiltersCodecs() throws Exception {
        String topJson = readFixture("/fixtures/radiobrowser/stations-top.json");
        String bdJson = readFixture("/fixtures/radiobrowser/stations-bd.json");

        List<RadioStationTrack> top = RadioBrowserSource.parseStations(topJson);
        assertFalse(top.isEmpty());
        assertFalse(top.get(0).isSeekable());
        assertEquals(-1L, top.get(0).getDurationMillis());
        assertEquals("Radio", top.get(0).getSourceLabel());

        List<RadioStationTrack> bd = RadioBrowserSource.parseStations(bdJson);
        assertFalse(bd.isEmpty());
        assertTrue(bd.stream().anyMatch(s -> "BD".equalsIgnoreCase(s.getCountryCode())));
    }

    @Test
    void rejectsUnsupportedCodecsUnlessHls() {
        assertTrue(RadioBrowserSource.isPlayableCodec("MP3", 0));
        assertTrue(RadioBrowserSource.isPlayableCodec("AAC", 0));
        assertTrue(RadioBrowserSource.isPlayableCodec("OGG", 1)); // HLS
        assertFalse(RadioBrowserSource.isPlayableCodec("OGG", 0));
        assertFalse(RadioBrowserSource.isPlayableCodec("OPUS", 0));
        assertFalse(RadioBrowserSource.isPlayableCodec("FLAC", 0));
    }

    private static String readFixture(String path) throws IOException {
        try (InputStream stream = RadioBrowserSourceTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "Missing fixture: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
