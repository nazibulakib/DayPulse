package com.daypulse.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

class LanguageSignalsTest {

    @Test
    void sensationalClickbaitArticleScoresHighSensationalismEmotionAndMismatchLowAttribution() {
        Article clickbait = new Article(
                "https://example.com/clickbait",
                "SHOCKING SECRET miracle banana trick YOU WON'T BELIEVE!",
                "Unknown",
                "Tabloid",
                "2026-12-05",
                List.of(
                        "Everyone in panic and furious outrage was stunned! INSANE chaos! UNBELIEVABLE disaster!",
                        "Nobody is talking about this terrifying nightmare here's why people cried in despair!"
                ),
                "Everyone in panic and furious outrage was stunned! INSANE chaos! UNBELIEVABLE disaster! Nobody is talking about this terrifying nightmare here's why people cried in despair!",
                25,
                0);

        LanguageAnalyzer analyzer = new LanguageAnalyzer();
        LanguageAnalyzer.LanguageReport report = analyzer.analyze(clickbait);
        assertEquals("Language signals", report.panelTitle());
        String combined = (report.panelTitle() + " " + report.disclaimer()).toLowerCase();
        assertFalse(combined.contains("verified"));
        assertFalse(combined.contains("trustworthy"));
        assertFalse(combined.contains("fake"));

        AnalysisAxis.AxisResult sens = axisById(report, "sensationalism");
        AnalysisAxis.AxisResult emo = axisById(report, "emotional-intensity");
        AnalysisAxis.AxisResult mismatch = axisById(report, "headline-mismatch");
        AnalysisAxis.AxisResult attr = axisById(report, "attribution");

        assertTrue(sens.score() >= 50.0, "Expected high sensationalism, got " + sens.score());
        assertTrue(emo.score() >= 50.0, "Expected high emotion, got " + emo.score());
        assertTrue(mismatch.score() >= 30.0, "Expected elevated headline mismatch, got " + mismatch.score());
        assertEquals(0.0, attr.score(), 1e-6);
        assertFalse(sens.matchedPhrases().isEmpty());
        assertFalse(emo.matchedPhrases().isEmpty());
    }

    @Test
    void balancedAttributedReportScoresHighAttributionAndHedgingLowSensationalism() {
        String body = """
                Researchers at Dhaka University expanded solar battery trials in rural districts this quarter. \
                According to Dr. Rahim, director of energy engineering, pilot output rose by twelve percent. \
                "Our measurements suggest battery maintenance remains manageable for local cooperatives," Dr. Rahim said. \
                However, independent analysts noted that monsoon cloud cover might reduce output partially during July. \
                Although initial results appear promising, officials stated further evaluation is scheduled.""";

        Article calm = new Article(
                "https://example.com/calm-report",
                "Dhaka solar battery trials report output results",
                "Staff Reporter",
                "Science Daily",
                "2026-12-05",
                List.of(body),
                body,
                67,
                4);

        LanguageAnalyzer analyzer = new LanguageAnalyzer();
        LanguageAnalyzer.LanguageReport report = analyzer.analyze(calm);

        AnalysisAxis.AxisResult sens = axisById(report, "sensationalism");
        AnalysisAxis.AxisResult mismatch = axisById(report, "headline-mismatch");
        AnalysisAxis.AxisResult attr = axisById(report, "attribution");
        AnalysisAxis.AxisResult hedge = axisById(report, "balance-hedging");

        assertEquals(0.0, sens.score(), 1e-6);
        assertEquals(0.0, mismatch.score(), 1e-6);
        assertTrue(attr.score() >= 40.0, "Expected high attribution, got " + attr.score());
        assertTrue(hedge.score() >= 40.0, "Expected strong balance/hedging, got " + hedge.score());
        assertFalse(attr.matchedPhrases().isEmpty());
        assertFalse(hedge.matchedPhrases().isEmpty());
    }

    private static AnalysisAxis.AxisResult axisById(LanguageAnalyzer.LanguageReport report, String id) {
        return report.axes().stream()
                .filter(a -> a.axisId().equals(id))
                .findFirst()
                .orElseThrow();
    }
}
