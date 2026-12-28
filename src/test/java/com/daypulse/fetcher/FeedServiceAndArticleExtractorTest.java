package com.daypulse.fetcher;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.exception.ParseFailedException;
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
import com.daypulse.model.Article;
import com.daypulse.model.HeadlineItem;

class FeedServiceAndArticleExtractorTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesDailyStarAndBbcXmlFeedsWithJsoupXmlParser() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T15:30:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FeedService feedService = new FeedService(new FakeHttpGateway(), vault);

        assertTrue(feedService.loadFeedConfigs().size() >= 5);

        String dailyStarXml = Files.readString(
                Path.of("src/test/resources/fixtures/veriread/rss-dailystar.xml"), StandardCharsets.UTF_8);
        List<HeadlineItem> dsItems = FeedService.parseXml(dailyStarXml, "The Daily Star (BD)", "Bangladesh", clock);
        assertFalse(dsItems.isEmpty());
        assertFalse(dsItems.get(0).title().contains("<a "), "Title must strip embedded XML anchor HTML tags");
        assertTrue(dsItems.get(0).link().startsWith("https://"));

        String bbcXml = Files.readString(
                Path.of("src/test/resources/fixtures/veriread/rss-bbc-asia.xml"), StandardCharsets.UTF_8);
        List<HeadlineItem> bbcItems = FeedService.parseXml(bbcXml, "BBC News Asia", "Asia", clock);
        assertFalse(bbcItems.isEmpty());
        assertTrue(bbcItems.get(0).publishedAt().isBefore(clock.instant().plusSeconds(3600)));
    }

    @Test
    void extractsCleanArticleAndRejectsPaywallOrScriptsCleanly() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T15:30:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        ArticleExtractor extractor = new ArticleExtractor(new FakeHttpGateway(), vault);

        String html = """
                <html><head>
                <meta property="og:site_name" content="Daily Science"/>
                <script type="application/ld+json">
                {
                  "@context": "https://schema.org",
                  "@type": "NewsArticle",
                  "headline": "Dhaka Solar Microgrids Expand Across Rural Communities",
                  "datePublished": "2026-12-05T08:00:00Z",
                  "author": { "@type": "Person", "name": "Nadia Rahman" }
                }
                </script>
                </head><body>
                <nav><a href="/home">Navigation Home</a></nav>
                <article>
                  <p>Engineers in northern Bangladesh installed twelve solar microgrids this month, supplying clean electricity to more than four hundred rural households.</p>
                  <p>According to Dr. Karim, battery storage costs dropped eighteen percent compared with previous installations.</p>
                  <div class="advertisement"><p>Sponsored ad text should not be kept here.</p></div>
                </article>
                <div id="comments"><p>Random reader comment should be stripped.</p></div>
                <footer>Footer link</footer>
                </body></html>
                """;

        Article article = extractor.parseHtml("https://science.example/microgrids", html);
        assertEquals("Dhaka Solar Microgrids Expand Across Rural Communities", article.title());
        assertEquals("Nadia Rahman", article.byline());
        assertEquals("Daily Science", article.sourceName());
        assertEquals("2026-12-05", article.publishedLabel());
        assertEquals(2, article.paragraphs().size());
        assertFalse(article.cleanText().contains("Sponsored ad"));
        assertFalse(article.cleanText().contains("Random reader comment"));

        String paywalled = """
                <html><head>
                <script type="application/ld+json">{"@type":"NewsArticle","isAccessibleForFree":false}</script>
                </head><body><p>Short preview</p></body></html>
                """;
        assertThrows(ParseFailedException.class,
                () -> extractor.parseHtml("https://paid.example/story", paywalled));
    }
}
