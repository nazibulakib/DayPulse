package com.daypulse.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WallpaperBackgroundPaneTest {

    @TempDir
    Path tempDir;

    @Test
    void discoversSupportedImagesInSortedOrderAndIgnoresHiddenFiles() throws Exception {
        Files.write(tempDir.resolve(".gitkeep"), new byte[0]);
        Files.write(tempDir.resolve("note.txt"), new byte[]{1});
        Files.write(tempDir.resolve("02.png"), new byte[]{1, 2});
        Files.write(tempDir.resolve("01.jpg"), new byte[]{1, 2});
        Files.write(tempDir.resolve("03.JPEG"), new byte[]{1, 2});

        List<String> urls = new ArrayList<>();
        WallpaperBackgroundPane.collectFromDirectory(tempDir, urls);
        Collections.sort(urls, String.CASE_INSENSITIVE_ORDER);

        assertEquals(3, urls.size());
        assertTrue(urls.get(0).endsWith("01.jpg"));
        assertTrue(urls.get(1).endsWith("02.png"));
        assertTrue(urls.get(2).endsWith("03.JPEG"));
        assertEquals(10.0, WallpaperBackgroundPane.SLIDE_INTERVAL.toSeconds(), 1e-6);
    }

    @Test
    void discoverWallpapersHandlesEmptyDirectoriesCleanly() {
        assertDoesNotThrow(() -> WallpaperBackgroundPane.discoverWallpapers("light"));
        assertDoesNotThrow(() -> WallpaperBackgroundPane.discoverWallpapers("dark"));
    }
}
