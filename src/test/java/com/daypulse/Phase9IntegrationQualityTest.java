package com.daypulse;

import com.daypulse.logic.AppEventBus;
import com.daypulse.model.CityLocation;
import com.daypulse.model.DemoOverrides;
import com.daypulse.model.ThemeMode;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.fetcher.FakeHttpGateway;
import com.daypulse.model.MoodProfile;
import com.daypulse.logic.TimeUtil;
import com.daypulse.model.SkyPhase;
import com.daypulse.model.SkyState;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.WeatherSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.logic.AppContext;

/**
 * Automated quality guardrails verifying WCAG AA contrast tokens, strict wording rules,
 * zero leftover removed music/API-key references, city-change synchronization, and offline stability.
 */
class Phase9IntegrationQualityTest {

    private static final Pattern CSS_COLOR_TOKEN = Pattern.compile("(-dp-[a-z-]+):\\s*(#[0-9A-Fa-f]{6});");

    @TempDir
    Path tempDir;

    @Test
    void darkAndLightCssMeetWcagAaNormalTextContrast() throws Exception {
        String darkCss = Files.readString(Path.of("src/main/resources/css/dark.css"));
        String lightCss = Files.readString(Path.of("src/main/resources/css/light.css"));

        var darkTokens = parseHexTokens(darkCss);
        var lightTokens = parseHexTokens(lightCss);

        String darkBg = darkTokens.get("-dp-bg");
        String lightBg = lightTokens.get("-dp-bg");

        assertContrastAtLeast(darkTokens.get("-dp-text"), darkBg, 4.5, "dark -dp-text");
        assertContrastAtLeast(darkTokens.get("-dp-text-muted"), darkBg, 4.5, "dark -dp-text-muted");
        assertContrastAtLeast(darkTokens.get("-dp-text-subtle"), darkBg, 4.5, "dark -dp-text-subtle");
        assertContrastAtLeast(darkTokens.get("-dp-primary-btn-text"), darkTokens.get("-dp-accent-amber"), 4.5, "dark primary btn");

        assertContrastAtLeast(lightTokens.get("-dp-text"), lightBg, 4.5, "light -dp-text");
        assertContrastAtLeast(lightTokens.get("-dp-text-muted"), lightBg, 4.5, "light -dp-text-muted");
        assertContrastAtLeast(lightTokens.get("-dp-text-subtle"), lightBg, 4.5, "light -dp-text-subtle");
        assertContrastAtLeast(lightTokens.get("-dp-primary-btn-text"), lightTokens.get("-dp-accent-amber"), 4.5, "light primary btn");
    }

    @Test
    void docsCssAndUiContainZeroForbiddenCredibilityWords() throws Exception {
        Pattern forbidden = Pattern.compile("(?i)\\b(verified|trustworthy|fake)\\b");
        List<Path> dirs = List.of(
                Path.of("README.md"),
                Path.of("docs"),
                Path.of("src/main/resources"),
                Path.of("src/main/java/com/daypulse/ui"),
                Path.of("src/main/java/com/daypulse/io"));

        for (Path root : dirs) {
            checkTreeMatchesZero(root, forbidden, "Forbidden word");
        }
    }

    @Test
    void productionCodeAndDocsContainZeroRemovedMusicOrKeyReferences() throws Exception {
        Pattern removed = Pattern.compile(
                "(Jamendo|SecretsStore|secrets\\.json|LocalLibrarySource|LocalTrack|RemoteTrack|"
                        + "PlaybackQueue|PlaylistStore|RepeatMode|ShuffleStrategy|MissingClientIdException|"
                        + "musicFolders|MusicSource)");
        List<Path> dirs = List.of(
                Path.of("README.md"),
                Path.of("docs"),
                Path.of("src/main/java"),
                Path.of("src/main/resources"));

        for (Path root : dirs) {
            checkTreeMatchesZero(root, removed, "Removed feature reference");
        }
    }

    @Test
    void cityChangePropagatesAcrossTimezonesThemeMoodAndOfflineFallback() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T14:00:00Z"), java.time.ZoneOffset.UTC);
        JsonStore json = new JsonStore();
        Vault vault = new Vault(tempDir, json, clock);
        AppEventBus bus = new AppEventBus();
        FakeHttpGateway fakeHttp = new FakeHttpGateway();

        AppContext ctx = new AppContext(clock, vault, json, bus, fakeHttp);
        try {
            CityLocation london = new CityLocation("London", "United Kingdom", 51.5072, -0.1276, "Europe/London");
            ctx.updateSettings(ctx.getSettings().withCity(london));

            assertEquals(london, ctx.getSettings().city());
            assertEquals(14, TimeUtil.nowInZone(clock, ctx.getSettings().city().zoneId()).getHour());
            assertEquals(ThemeMode.LIGHT, ctx.resolveActiveThemeMode());

            CityLocation tokyo = new CityLocation("Tokyo", "Japan", 35.6762, 139.6503, "Asia/Tokyo");
            ctx.updateSettings(ctx.getSettings().withCity(tokyo));
            LocalTime tokyoLocal = TimeUtil.nowInZone(clock, ctx.getSettings().city().zoneId()).toLocalTime();
            assertEquals(23, tokyoLocal.getHour());
            assertEquals(ThemeMode.DARK, ctx.resolveActiveThemeMode());

            WeatherSnapshot rainSnapshot = new WeatherSnapshot(
                    tokyo, 11.0, WeatherCondition.RAIN, 90, 2.4, 28.0, 28,
                    LocalTime.of(6, 35), LocalTime.of(16, 30), List.of(), clock.instant(), false);
            SkyState sky = SkyState.compute(rainSnapshot, tokyoLocal, DemoOverrides.none());
            assertEquals(SkyPhase.NIGHT, sky.phase());

            MoodProfile mood = ctx.getMoodMapper().mapMood(rainSnapshot.currentCondition(), sky.phase());
            assertEquals("Lo-fi / Chill", mood.displayLabel());
            assertEquals("lofi", mood.primaryTag());

            ctx.updateDemoOverrides(new DemoOverrides(
                    DemoOverrides.WeatherConditionOverride.LIVE,
                    DemoOverrides.AqiOverride.LIVE,
                    DemoOverrides.TimeOfDayOverride.LIVE,
                    true));
            assertTrue(ctx.getHttpGateway().isSimulatedOffline());
            assertDoesNotThrow(ctx::clearAllCaches);
        } finally {
            ctx.getPlayerEngine().shutdown();
        }
    }

    private static void checkTreeMatchesZero(Path root, Pattern pattern, String label) throws Exception {
        if (Files.isRegularFile(root)) {
            checkNoMatch(root, pattern, label);
        } else if (Files.isDirectory(root)) {
            try (var stream = Files.walk(root)) {
                for (Path p : stream.filter(Files::isRegularFile).toList()) {
                    String name = p.getFileName().toString().toLowerCase();
                    if (name.endsWith(".md") || name.endsWith(".css") || name.endsWith(".html")
                            || name.endsWith(".json") || name.endsWith(".java")) {
                        checkNoMatch(p, pattern, label);
                    }
                }
            }
        }
    }

    private static void checkNoMatch(Path file, Pattern forbidden, String label) throws Exception {
        String content = Files.readString(file);
        Matcher m = forbidden.matcher(content);
        if (m.find()) {
            fail(label + " '" + m.group() + "' found in " + file);
        }
    }

    private static java.util.Map<String, String> parseHexTokens(String css) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        Matcher m = CSS_COLOR_TOKEN.matcher(css);
        while (m.find()) {
            map.put(m.group(1), m.group(2));
        }
        return map;
    }

    private static void assertContrastAtLeast(String fgHex, String bgHex, double minRatio, String label) {
        assertNotNull(fgHex, "Missing token for " + label);
        assertNotNull(bgHex, "Missing background token for " + label);
        double ratio = contrastRatio(fgHex, bgHex);
        assertTrue(ratio >= minRatio,
                label + " contrast " + String.format("%.2f", ratio) + ":1 below " + minRatio + ":1");
    }

    private static double contrastRatio(String hexA, String hexB) {
        double la = relativeLuminance(hexA);
        double lb = relativeLuminance(hexB);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double relativeLuminance(String hex) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        return 0.2126 * linearize(r / 255.0)
                + 0.7152 * linearize(g / 255.0)
                + 0.0722 * linearize(b / 255.0);
    }

    private static double linearize(double srgb) {
        return srgb <= 0.03928 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }
}
