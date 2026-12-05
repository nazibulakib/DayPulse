package com.daypulse.web;

import com.daypulse.core.DailyRecord;
import com.daypulse.core.DigestSection;
import com.daypulse.core.StreakState;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemeMode;
import com.daypulse.data.AtomicFiles;
import com.daypulse.weather.HourlyPoint;
import com.daypulse.weather.WeatherCondition;
import com.daypulse.weather.WeatherSnapshot;
import com.daypulse.core.CityLocation;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DigestSecurityAndExportTest {

    @TempDir
    Path tempDir;

    @Test
    void exportedDigestHtmlMakesZeroNetworkRequestsAndIncludesInlineSvgAndCss() throws Exception {
        CityLocation dhaka = CityLocation.DHAKA;
        WeatherSnapshot weather = new WeatherSnapshot(
                dhaka,
                26.0, WeatherCondition.CLEAR, 10, 2.0, 20.0, 45,
                LocalTime.of(6, 15), LocalTime.of(17, 15),
                List.of(
                        new HourlyPoint(LocalDateTime.of(2026, 12, 5, 9, 0), 24.0, 5, 3.0, WeatherCondition.CLEAR, 10, 18.0, 45),
                        new HourlyPoint(LocalDateTime.of(2026, 12, 5, 12, 0), 29.0, 10, 6.0, WeatherCondition.CLEAR, 15, 22.0, 52)
                ),
                Instant.parse("2026-12-05T08:00:00Z"),
                false);

        DailyRecord rec = DailyRecord.empty(LocalDate.of(2026, 12, 5))
                .withViewedPulse()
                .withDrinkLogged()
                .withFocusCompleted(25)
                .withListeningSecondsAdded(720);

        List<DigestSection> sections = List.of(
                new DigestSection("morning-pulse", "Morning Pulse", "#FFB86B", "<p>Sunny 26&deg;C</p>", "Sunny", 1),
                new DigestSection("veriread", "VeriRead", "#60A5FA", "<p>1 article read</p>", "1 read", 2)
        );

        String html = DigestBuilder.buildHtml(
                ThemeMode.DARK,
                "Dhaka",
                LocalDate.of(2026, 12, 5),
                new StreakState(3, 5, LocalDate.of(2026, 12, 5)),
                rec,
                sections,
                weather,
                TemperatureUnit.CELSIUS);

        Path exported = tempDir.resolve("digest.html");
        AtomicFiles.writeAtomic(exported, html);
        String diskHtml = AtomicFiles.readString(exported);

        Document doc = Jsoup.parse(diskHtml);

        // Zero external scripts, stylesheets, images, frames, or media
        assertTrue(doc.select("script, link, img, iframe, object, embed, video, audio, source").isEmpty(),
                "Exported digest must not contain scripts, images, frames, or external links");

        // Strict CSP disables scripts & images inside standalone HTML
        Element csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]");
        assertNotNull(csp);
        assertTrue(csp.attr("content").contains("script-src 'none'"));
        assertTrue(csp.attr("content").contains("img-src 'none'"));

        // Inline stylesheet contains zero url(...) or @import network directives
        String styleText = doc.select("style").text().toLowerCase();
        assertFalse(styleText.contains("@import"));
        assertFalse(styleText.contains("http://"));
        assertFalse(styleText.contains("https://"));

        // Inline SVG chart exists cleanly without external refs
        assertEquals(1, doc.select("svg polyline").size());

        // No event handlers (onclick, onerror, etc.) anywhere in exported DOM
        for (Element el : doc.getAllElements()) {
            for (Attribute attr : el.attributes()) {
                assertFalse(attr.getKey().toLowerCase().startsWith("on"),
                        "Unexpected inline event handler attribute: " + attr.getKey());
            }
        }

        // Strict wording rule verification on generated Digest HTML
        String textLower = doc.text().toLowerCase();
        assertFalse(textLower.contains("verified"));
        assertFalse(textLower.contains("trustworthy"));
        assertFalse(textLower.contains("fake"));
    }

    @Test
    void rejectsHtmlAndScriptInjectionFromScrapedTextOrUnsafeUrls() {
        String xssPayload = "<script>alert('xss')</script>"
                + "<img src=\"https://evil.example/pixel.png\" onerror=\"fetch('https://evil.example')\"/>"
                + "<iframe src=\"javascript:alert(1)\"></iframe>";

        // Test escaping in dynamic fields AND Jsoup safelist scrubbing of section fragments
        DigestSection dirtySection = new DigestSection(
                "veriread",
                "VeriRead",
                "red;background:url(https://evil.example)",
                "<p>Title: " + HtmlEscape.escape(xssPayload) + "</p>" + xssPayload
                        + "<a href=\"javascript:alert(2)\">bad link</a>"
                        + "<a href=\"https://en.wikipedia.org/wiki/Bangladesh\">safe link</a>",
                xssPayload,
                2);

        String resultHtml = DigestBuilder.buildHtml(
                ThemeMode.LIGHT,
                xssPayload,
                LocalDate.of(2026, 12, 5),
                StreakState.empty(),
                DailyRecord.empty(LocalDate.of(2026, 12, 5)),
                List.of(dirtySection),
                null,
                TemperatureUnit.CELSIUS);

        assertFalse(resultHtml.contains("<script>"), "Raw <script> tag leaked into Digest HTML");
        assertFalse(resultHtml.contains("<iframe"), "Raw <iframe> tag leaked into Digest HTML");
        assertFalse(resultHtml.contains("<img"), "Raw <img> tag leaked into Digest HTML");
        assertFalse(resultHtml.contains("javascript:alert(2)"), "Unsafe href link survived Jsoup cleaning");
        assertTrue(resultHtml.contains("&lt;script&gt;"), "Escaped text should preserve benign display");
        assertTrue(resultHtml.contains("https://en.wikipedia.org/wiki/Bangladesh"));

        Document parsed = Jsoup.parse(resultHtml);
        assertTrue(parsed.select("script, iframe, img, object, embed").isEmpty());
        for (Element el : parsed.getAllElements()) {
            for (Attribute attr : el.attributes()) {
                assertFalse(attr.getKey().toLowerCase().startsWith("on"),
                        "DOM element leaked event handler attribute: " + attr.getKey());
                assertFalse(attr.getValue().contains("evil.example"),
                        "Attacker domain survived inside HTML attribute: " + attr.getKey());
                assertFalse(attr.getValue().toLowerCase().startsWith("javascript:"),
                        "javascript: URI survived inside DOM attribute: " + attr.getKey());
            }
        }

        assertFalse(HtmlEscape.isAllowedExternalUrl("javascript:alert(1)"));
        assertFalse(HtmlEscape.isAllowedExternalUrl("file:///etc/passwd"));
        assertFalse(HtmlEscape.isAllowedExternalUrl("data:text/html,<script>1</script>"));
        assertTrue(HtmlEscape.isAllowedExternalUrl("https://open-meteo.com"));
    }
}
