package com.daypulse.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.Station;

class M3uCodecTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsFavoriteRadioStationsViaUtf8M3u() throws Exception {
        Station s1 = new Station(
                "58940095-dc8b-477f-a7e1-cbac01932f5c",
                "Mellow Bangla",
                "https://radio.mellowbangla.com/stream",
                "https://radio.mellowbangla.com/stream",
                "https://www.mellowbangla.com/icon.png",
                "Bangladesh",
                "bengali",
                "bangla,folk",
                "MP3",
                192,
                508,
                true);
        Station s2 = new Station(
                "960cf833-0601-11e8-ae97-52543be04c81",
                "SomaFM Groove Salad",
                "https://ice4.somafm.com/groovesalad-128-mp3",
                "https://ice4.somafm.com/groovesalad-128-mp3",
                "https://somafm.com/img3/groovesalad-400.jpg",
                "United States",
                "english",
                "ambient,chill",
                "MP3",
                128,
                47957,
                true);

        Path m3uFile = tempDir.resolve("favorites.m3u");
        M3uCodec.write(m3uFile, "DayPulse Favorites", List.of(s1, s2));

        String raw = Files.readString(m3uFile, StandardCharsets.UTF_8);
        assertTrue(raw.startsWith("#EXTM3U"));
        assertTrue(raw.contains("#PLAYLIST:DayPulse Favorites"));
        assertTrue(raw.contains("Mellow Bangla"));

        List<Station> parsed = M3uCodec.read(m3uFile);
        assertEquals(2, parsed.size());
        assertEquals("Mellow Bangla", parsed.get(0).name());
        assertEquals("Bangladesh", parsed.get(0).country());
        assertEquals(192, parsed.get(0).bitrate());
        assertEquals("https://radio.mellowbangla.com/stream", parsed.get(0).effectiveStreamUrl());
        assertEquals("SomaFM Groove Salad", parsed.get(1).name());
        assertEquals("MP3", parsed.get(1).codec());
    }

    @Test
    void readsExternalBomM3uStreamsSafely() throws Exception {
        Path m3u = tempDir.resolve("external.m3u");
        Files.writeString(m3u,
                "\uFEFF#EXTM3U\n# Comment\n#EXTINF:-1,Chill Stream — UK\nhttps://media-ssl.musicradio.com/ChillMP3\n",
                StandardCharsets.UTF_8);

        List<Station> stations = M3uCodec.read(m3u);
        assertEquals(1, stations.size());
        assertEquals("Chill Stream", stations.get(0).name());
        assertEquals("UK", stations.get(0).country());
        assertTrue(stations.get(0).https());
    }
}
