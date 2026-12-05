package com.daypulse.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SecretsStoreTest {

    @TempDir
    Path tempDir;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void savesAndReadsKeysWithEnvFallback() throws Exception {
        Map<String, String> env = Map.of(SecretsStore.ENV_JAMENDO_CLIENT_ID, "env-client-123");
        SecretsStore store = new SecretsStore(tempDir, new JsonStore(), clock, env::get);

        assertEquals("env-client-123", store.getJamendoClientId().orElseThrow());

        store.save(new SecretsStore.SecretsData("  local-id-999 ", ""));
        assertEquals("local-id-999", store.getJamendoClientId().orElseThrow());
        assertTrue(store.getYoutubeApiKey().isEmpty());
    }

    @Test
    void quarantinesCorruptSecretsFile() throws Exception {
        SecretsStore store = new SecretsStore(tempDir, new JsonStore(), clock, key -> null);
        Files.writeString(tempDir.resolve("secrets.json"), "not-json");

        assertTrue(store.getJamendoClientId().isEmpty());
        assertTrue(Files.exists(tempDir.resolve("quarantine")));
    }
}
