package com.daypulse.fetcher;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.logic.EntityExtractor;
import com.daypulse.logic.RsvpController;
import com.daypulse.model.Article;

class WikipediaAndRsvpTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesStandardDisambiguationAndNotFoundWikipediaSummaries() throws Exception {
        String bdJson = Files.readString(
                Path.of("src/test/resources/fixtures/veriread/wiki-bangladesh.json"), StandardCharsets.UTF_8);
        String disambigJson = Files.readString(
                Path.of("src/test/resources/fixtures/veriread/wiki-disambig.json"), StandardCharsets.UTF_8);
        String notFoundJson = Files.readString(
                Path.of("src/test/resources/fixtures/veriread/wiki-notfound.json"), StandardCharsets.UTF_8);

        Clock clock = Clock.fixed(Instant.parse("2026-12-05T16:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeHttpGateway http = new FakeHttpGateway();
        http.stubOk("https://en.wikipedia.org/api/rest_v1/page/summary/Bangladesh", bdJson);
        http.stubOk("https://en.wikipedia.org/api/rest_v1/page/summary/Mercury", disambigJson);
        http.stubStatus("https://en.wikipedia.org/api/rest_v1/page/summary/Zqxwvut", 404, notFoundJson);

        WikipediaService wiki = new WikipediaService(http, vault);
        WikipediaService.WikiSummary bd = wiki.lookupSummary("Bangladesh");
        assertEquals(WikipediaService.SummaryStatus.STANDARD, bd.status());
        assertEquals("Bangladesh", bd.title());
        assertTrue(bd.extract().contains("South Asia"));
        assertFalse(bd.thumbnailUrl().isBlank());
        assertTrue(bd.pageUrl().startsWith("https://en.wikipedia.org/wiki/"));

        WikipediaService.WikiSummary mercury = wiki.lookupSummary("Mercury");
        assertEquals(WikipediaService.SummaryStatus.DISAMBIGUATION, mercury.status());

        WikipediaService.WikiSummary missing = wiki.lookupSummary("Zqxwvut");
        assertEquals(WikipediaService.SummaryStatus.NOT_FOUND, missing.status());

        // Cached offline still works cleanly
        http.setSimulatedOffline(true);
        assertEquals("Bangladesh", wiki.lookupSummary("Bangladesh").title());
    }

    @Test
    void extractsNamedEntitiesAndDrivesRsvpTimerWithPunctuationPauses() {
        Article sample = new Article(
                "https://example.com/bd",
                "Bangladesh and World Bank Launch Dhaka River Project",
                "Reporter",
                "News",
                "2026-12-05",
                List.of("In Bangladesh, engineers from World Bank partnered with Dhaka teams on river cleanup."),
                "In Bangladesh, engineers from World Bank partnered with Dhaka teams on river cleanup.",
                14,
                1);

        List<String> entities = EntityExtractor.extractTopEntities(sample, 3);
        assertFalse(entities.isEmpty());
        assertTrue(entities.contains("World Bank") || entities.contains("Bangladesh"));

        RsvpController rsvp = new RsvpController();
        rsvp.setWpm(300); // 200ms base per word
        rsvp.loadText("Hello world. Unbelievable extraordinary speed.");
        assertEquals(5, rsvp.getWordCount());

        RsvpController.RsvpWord first = rsvp.getCurrentWord();
        assertEquals("Hello", first.fullWord());
        assertEquals("e", first.orpChar()); // length 5 -> index 1

        rsvp.play();
        assertFalse(rsvp.onFrame(100_000_000L)); // 100ms < 200ms
        assertTrue(rsvp.onFrame(110_000_000L));  // 210ms >= 200ms -> advances to "world."
        assertEquals(1, rsvp.getCurrentIndex());

        // "world." ends with '.', multiplier = 1.9 -> needs 380ms
        assertFalse(rsvp.onFrame(250_000_000L));
        assertTrue(rsvp.onFrame(150_000_000L));  // total 400ms >= 380ms -> advances to "Unbelievable"
        assertEquals(2, rsvp.getCurrentIndex());

        rsvp.seekToIndex(4);
        rsvp.rewindTenWords();
        assertEquals(0, rsvp.getCurrentIndex());
    }
}
