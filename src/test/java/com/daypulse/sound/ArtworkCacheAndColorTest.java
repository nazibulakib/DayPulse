package com.daypulse.sound;

import com.daypulse.data.JsonStore;
import com.daypulse.data.Vault;
import com.daypulse.net.FakeHttpGateway;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ArtworkCacheAndColorTest {

    @TempDir
    Path tempDir;

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration d) {
            this.current = this.current.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void cachesArtworkThumbnailsForSevenDaysAndRejectsHtmlPayloads() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T08:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeHttpGateway http = new FakeHttpGateway();
        ArtworkCache cache = new ArtworkCache(http, vault);

        String url = "https://cdn.example.com/album-300.png";
        byte[] fakePng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3, 4};
        http.stubBytes(url, fakePng);

        Optional<byte[]> loaded = cache.fetchBytes(url);
        assertTrue(loaded.isPresent());
        assertArrayEquals(fakePng, loaded.get());
        assertEquals(1, http.getRequestedUrls().size());

        // Second call within 7 days uses disk cache without hitting network
        http.setSimulatedOffline(true);
        Optional<byte[]> hit = cache.fetchBytes(url);
        assertTrue(hit.isPresent());
        assertEquals(1, http.getRequestedUrls().size());

        // Advance past 7-day TTL and stub new artwork bytes online
        clock.advance(Duration.ofDays(8));
        http.setSimulatedOffline(false);
        byte[] refreshedPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 9, 9, 9, 9};
        http.stubBytes(url, refreshedPng);
        Optional<byte[]> refreshed = cache.fetchBytes(url);
        assertTrue(refreshed.isPresent());
        assertArrayEquals(refreshedPng, refreshed.get());
        assertEquals(2, http.getRequestedUrls().size());

        // HTML error pages must never be stored
        String htmlUrl = "https://cdn.example.com/error.png";
        http.stubBytes(htmlUrl, "<html>404 Not Found</html>".getBytes(StandardCharsets.UTF_8));
        assertTrue(cache.fetchBytes(htmlUrl).isEmpty());
    }

    @Test
    void extractsVividAccentColorIgnoringBlackWhiteAndTransparentPixels() {
        WritableImage img = new WritableImage(16, 16);
        PixelWriter pw = img.getPixelWriter();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (x < 6) {
                    pw.setColor(x, y, Color.BLACK);
                } else if (x < 10) {
                    pw.setColor(x, y, Color.WHITE);
                } else {
                    pw.setColor(x, y, Color.web("#10B981")); // vivid emerald
                }
            }
        }

        Color accent = ArtColorExtractor.extractAccent(img, "Fallback");
        assertTrue(accent.getHue() > 110 && accent.getHue() < 190, "Expected emerald/green hue, got " + accent.getHue());

        Color[] p1 = ArtColorExtractor.gradientPair("Midnight Lo-fi");
        Color[] p2 = ArtColorExtractor.gradientPair("Midnight Lo-fi");
        assertEquals(p1[0], p2[0]);
        assertEquals(p1[1], p2[1]);
    }
}
