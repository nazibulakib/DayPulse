package com.daypulse.sound;

import com.daypulse.data.JsonStore;
import com.daypulse.data.SecretsStore;
import com.daypulse.data.Vault;
import com.daypulse.net.FakeHttpGateway;
import com.daypulse.util.MissingClientIdException;
import com.daypulse.util.ParseFailedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JamendoSourceTest {

    @TempDir
    Path tempDir;

    @Test
    void throwsMissingClientIdWhenNotConfigured() {
        JsonStore json = new JsonStore();
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        SecretsStore secrets = new SecretsStore(tempDir, json, clock, k -> null);
        Vault vault = new Vault(tempDir, json, clock);
        JamendoSource source = new JamendoSource(new FakeHttpGateway(), secrets, vault);

        assertFalse(source.hasClientId());
        assertThrows(MissingClientIdException.class,
                () -> source.search("ambient", "chill", JamendoSource.JamendoSort.POPULAR));
    }

    @Test
    void parsesSampleFixtureReadsKeyFromEnvOrSecretsAndFallsBackOffline() throws Exception {
        String sampleJson = Files.readString(
                Path.of("src/test/resources/fixtures/jamendo/tracks-sample.json"),
                StandardCharsets.UTF_8);

        JsonStore json = new JsonStore();
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        SecretsStore secrets = new SecretsStore(tempDir, json, clock,
                Map.of(SecretsStore.ENV_JAMENDO_CLIENT_ID, "demo_id_123")::get);
        Vault vault = new Vault(tempDir, json, clock);
        FakeHttpGateway http = new FakeHttpGateway();

        String expectedUrl = JamendoSource.buildRequestUrl(
                "demo_id_123", "", "chill", JamendoSource.JamendoSort.POPULAR, 25);
        http.stubOk(expectedUrl, sampleJson);

        JamendoSource source = new JamendoSource(http, secrets, vault);
        assertTrue(source.hasClientId());

        List<Track> tracks = source.search("", "chill", JamendoSource.JamendoSort.POPULAR);
        assertEquals(2, tracks.size());
        Track first = tracks.get(0);
        assertEquals("Morning Mist", first.getTitle());
        assertEquals("Ketsa", first.getArtist());
        assertEquals(215_000L, first.getDurationMillis());
        assertEquals("CC BY-NC-ND 3.0", first.getLicenseLabel());
        assertTrue(first.getArtworkUri().contains("jamendo.com"));

        // Cached / offline still returns saved tracks
        http.setSimulatedOffline(true);
        List<Track> cached = source.search("", "chill", JamendoSource.JamendoSort.POPULAR);
        assertEquals(2, cached.size());
    }

    @Test
    void surfacesFriendlyErrorOnSuspendedClientIdFixture() throws Exception {
        String errorJson = Files.readString(
                Path.of("src/test/resources/fixtures/jamendo/tracks-chill.json"),
                StandardCharsets.UTF_8);

        JsonStore json = new JsonStore();
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        SecretsStore secrets = new SecretsStore(tempDir, json, clock, k -> null);
        secrets.save(new SecretsStore.SecretsData("709fa152", ""));
        Vault vault = new Vault(tempDir, json, clock);
        FakeHttpGateway http = new FakeHttpGateway();

        String url = JamendoSource.buildRequestUrl("709fa152", "", "chill", JamendoSource.JamendoSort.NEWEST, 25);
        http.stubOk(url, errorJson);

        JamendoSource source = new JamendoSource(http, secrets, vault);
        ParseFailedException ex = assertThrows(ParseFailedException.class,
                () -> source.search("", "chill", JamendoSource.JamendoSort.NEWEST));
        assertTrue(ex.getMessage().contains("code 11"));
        assertTrue(ex.getMessage().contains("Settings"));
    }

    @Test
    void formatsCreativeCommonsLicenseLabels() {
        assertEquals("CC BY-NC-ND 3.0",
                JamendoSource.formatLicenseLabel("https://creativecommons.org/licenses/by-nc-nd/3.0/"));
        assertEquals("CC0 1.0 Public Domain",
                JamendoSource.formatLicenseLabel("https://creativecommons.org/publicdomain/zero/1.0/"));
        assertEquals("Creative Commons", JamendoSource.formatLicenseLabel(""));
    }
}
