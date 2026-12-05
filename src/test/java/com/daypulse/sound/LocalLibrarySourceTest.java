package com.daypulse.sound;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LocalLibrarySourceTest {

    @TempDir
    Path tempDir;

    @Test
    void recursivelyScansSupportedAudioAndParsesArtistTitleFromFilename() throws Exception {
        Path sub = tempDir.resolve("chill/lofi");
        Files.createDirectories(sub);
        Files.writeString(tempDir.resolve("Nujabes - Feather.mp3"), "mp3");
        Files.writeString(sub.resolve("ambient_rain.wav"), "wav");
        Files.writeString(sub.resolve("acoustic.m4a"), "m4a");
        Files.writeString(sub.resolve("unsupported.ogg"), "ogg");
        Files.writeString(tempDir.resolve("readme.txt"), "txt");

        LocalLibrarySource source = new LocalLibrarySource(() -> List.of(tempDir.toString()));
        List<Track> all = source.browse("", "", "");

        assertEquals(3, all.size());
        Track nujabes = all.stream().filter(t -> t.getTitle().equals("Feather")).findFirst().orElseThrow();
        assertEquals("Nujabes", nujabes.getArtist());
        assertTrue(nujabes.isSeekable());
        assertEquals("Local", nujabes.getSourceLabel());

        List<Track> filtered = source.browse("rain", "", "");
        assertEquals(1, filtered.size());
        assertEquals("ambient_rain", filtered.get(0).getTitle());
    }
}
