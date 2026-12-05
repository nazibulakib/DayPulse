package com.daypulse.sound;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class M3uCodecTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsMixedLocalAndRemoteTracks() throws Exception {
        Path audio = tempDir.resolve("morning.mp3");
        Files.writeString(audio, "fake-mp3-data", StandardCharsets.UTF_8);

        LocalTrack local = new LocalTrack(audio.toString(), "Morning Song", "Artist A", "Album 1", 125_000L);
        RemoteTrack remote = new RemoteTrack(
                "jamendo:1630628",
                "Morning Mist",
                "Ketsa",
                "Ambient Horizons",
                "",
                "https://prod-1.storage.jamendo.com/?trackid=1630628&format=mp32",
                215_000L,
                "Jamendo",
                "CC BY-NC-ND 3.0");

        Path m3uFile = tempDir.resolve("study-mix.m3u");
        M3uCodec.write(m3uFile, "Study Mix", List.of(local, remote));

        String raw = Files.readString(m3uFile, StandardCharsets.UTF_8);
        assertTrue(raw.startsWith("#EXTM3U"));
        assertTrue(raw.contains("#PLAYLIST:Study Mix"));
        assertTrue(raw.contains("#EXTINF:125,Artist A - Morning Song"));
        assertTrue(raw.contains("#EXTINF:215,Ketsa - Morning Mist"));

        List<Track> parsed = M3uCodec.read(m3uFile);
        assertEquals(2, parsed.size());
        assertInstanceOf(LocalTrack.class, parsed.get(0));
        assertEquals("Morning Song", parsed.get(0).getTitle());
        assertEquals("Artist A", parsed.get(0).getArtist());
        assertEquals(125_000L, parsed.get(0).getDurationMillis());

        assertInstanceOf(RemoteTrack.class, parsed.get(1));
        assertEquals("Morning Mist", parsed.get(1).getTitle());
        assertEquals("Ketsa", parsed.get(1).getArtist());
        assertEquals("https://prod-1.storage.jamendo.com/?trackid=1630628&format=mp32", parsed.get(1).getMediaUri());
    }

    @Test
    void readsRelativePathsAndHandlesBomSafely() throws Exception {
        Path m3u = tempDir.resolve("relative.m3u");
        Files.writeString(m3u,
                "\uFEFF#EXTM3U\n# Comment line\n#EXTINF:180,Lo-fi Track\nsub/chill.mp3\n",
                StandardCharsets.UTF_8);

        List<Track> tracks = M3uCodec.read(m3u);
        assertEquals(1, tracks.size());
        assertEquals("Lo-fi Track", tracks.get(0).getTitle());
        assertEquals(tempDir.resolve("sub/chill.mp3").toAbsolutePath().toString(),
                ((LocalTrack) tracks.get(0)).getFilePath());
    }
}
