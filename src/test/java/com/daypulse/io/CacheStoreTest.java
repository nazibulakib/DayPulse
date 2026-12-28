package com.daypulse.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.CacheEntry;

class CacheStoreTest {

    @TempDir
    Path tempDir;

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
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

    public record SamplePayload(String city, double temp) {}

    @Test
    void honorsTtlForFreshLookupsWhileKeepingStaleFallback() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T08:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        CacheStore<SamplePayload> store = vault.cache("weather", SamplePayload.class);

        store.put("dhaka", new SamplePayload("Dhaka", 26.5), Duration.ofMinutes(15));

        clock.advance(Duration.ofMinutes(10));
        CacheEntry<SamplePayload> fresh = store.getIfFresh("dhaka");
        assertNotNull(fresh);
        assertEquals(26.5, fresh.value().temp());

        clock.advance(Duration.ofMinutes(10)); // now t + 20m (expired)
        assertNull(store.getIfFresh("dhaka"));
        CacheEntry<SamplePayload> stale = store.getStale("dhaka");
        assertNotNull(stale);
        assertEquals("Dhaka", stale.value().city());
    }

    @Test
    void quarantinesCorruptCacheEntry() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T08:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        CacheStore<SamplePayload> store = vault.cache("weather", SamplePayload.class);

        store.put("dhaka", new SamplePayload("Dhaka", 25.0), Duration.ofMinutes(15));
        Path cacheDir = vault.getCacheDir().resolve("weather");
        try (Stream<Path> files = Files.list(cacheDir)) {
            Path cacheFile = files.findFirst().orElseThrow();
            Files.writeString(cacheFile, "{broken");
        }

        assertNull(store.getStale("dhaka"));
        try (Stream<Path> quarantined = Files.list(vault.getQuarantineDir())) {
            assertEquals(1, quarantined.count());
        }
    }
}
