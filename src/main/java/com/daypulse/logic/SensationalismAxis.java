package com.daypulse.logic;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

/**
 * {@link AnalysisAxis} scoring hype superlatives, curiosity-gap hooks, exclamation bursts,
 * and non-acronym ALL-CAPS emphasis per 100 words.
 */
public class SensationalismAxis extends AnalysisAxis {

    private static final List<String> HYPE_WORDS = List.of(
            "shocking", "unprecedented", "bombshell", "stunning", "explosive", "catastrophic",
            "miracle", "outrageous", "jaw-dropping", "insane", "nightmare", "slammed",
            "blasted", "destroyed", "crushed", "mind-blowing", "sensational", "secret",
            "exposed", "unbelievable", "earth-shattering", "devastated");

    private static final List<String> CURIOSITY_GAPS = List.of(
            "you won't believe", "what happens next", "the real reason", "here's why",
            "they don't want you", "wait until you see", "nobody is talking about",
            "this is why", "doctors hate", "the truth about");

    private static final Set<String> KNOWN_ACRONYMS = Set.of(
            "USA", "USD", "BDT", "EUR", "GBP", "BBC", "NPR", "CNN", "UN", "EU", "UK",
            "WHO", "NASA", "GDP", "AI", "CEO", "CFO", "CTO", "UNESCO", "NATO", "IMF",
            "HTTP", "HTTPS", "HTML", "XML", "RSS", "API", "JSON", "URL", "WPM", "COVID", "DNA");

    private static final Pattern ALL_CAPS_WORD = Pattern.compile("\\b[A-Z]{3,}\\b");
    private static final Pattern EXCLAMATION_BURST = Pattern.compile("[!?]{2,}|!");

    public SensationalismAxis() {
        super(
                "sensationalism",
                "Sensationalism",
                "Measures superlative adjectives, curiosity-gap headlines, ALL-CAPS words, and exclamation marks.");
    }

    @Override
    public AxisResult score(Article article) {
        if (article == null || article.wordCount() <= 0) {
            return new AxisResult(getId(), getDisplayName(), 0, "No text analyzed.", List.of());
        }
        Set<String> matched = new LinkedHashSet<>();
        String headline = article.title();
        if (headline == null) {
            headline = "";
        }
        String body = article.cleanText();
        if (body == null) {
            body = "";
        }

        int headlineHype = countPhraseOccurrences(headline, HYPE_WORDS, matched);
        int bodyHype = countPhraseOccurrences(body, HYPE_WORDS, matched);
        int curiosityHits = countPhraseOccurrences(headline + "\n" + body, CURIOSITY_GAPS, matched);

        int capsHits = 0;
        Matcher capsMatcher = ALL_CAPS_WORD.matcher(headline + "\n" + body);
        while (capsMatcher.find()) {
            String token = capsMatcher.group();
            if (!KNOWN_ACRONYMS.contains(token)) {
                capsHits++;
                matched.add(token);
            }
        }

        int bangHits = 0;
        Matcher bangMatcher = EXCLAMATION_BURST.matcher(headline + "\n" + body);
        while (bangMatcher.find()) {
            String token = bangMatcher.group();
            if (token.length() > 1) {
                bangHits += 2;
            } else {
                bangHits += 1;
            }
        }

        double rawPoints = (headlineHype * 3.0) + (bodyHype * 1.5) + (curiosityHits * 4.0)
                + (capsHits * 2.0) + (bangHits * 2.5);
        double density = densityPer100Words(rawPoints, article.wordCount());
        double finalScore = roundAndClamp(density * 8.0);

        String explanation = String.format(Locale.ROOT,
                "Hype terms: %d · Curiosity hooks: %d · Emphasis caps: %d · Exclamations: %d (scaled %.1f pts/100w -> %.0f/100)",
                headlineHype + bodyHype, curiosityHits, capsHits, bangHits, density, finalScore);

        return new AxisResult(getId(), getDisplayName(), finalScore, explanation, List.copyOf(matched));
    }
}
