package com.daypulse.logic;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

/**
 * {@link AnalysisAxis} quantifying epistemic hedging, nuance qualifiers, and opposing-view
 * transition markers per 100 words.
 */
public class BalanceHedgingAxis extends AnalysisAxis {

    private static final List<String> CONTRAST_MARKERS = List.of(
            "however", "although", "even though", "on the other hand", "critics argue",
            "critics warn", "opponents say", "supporters say", "by contrast", "meanwhile",
            "despite", "nevertheless", "nonetheless", "conversely", "at the same time",
            "while some", "others argue");

    private static final List<String> HEDGE_WORDS = List.of(
            "may", "might", "could", "suggests", "appears to", "estimated",
            "approximately", "roughly", "partially", "largely", "often", "sometimes",
            "potentially", "likely", "unlikely", "preliminary", "uncertain", "remains unclear");

    public BalanceHedgingAxis() {
        super(
                "balance-hedging",
                "Balance / Hedging",
                "Measures presence of contrasting perspectives, qualifiers, and cautious epistemic framing.");
    }

    @Override
    public AxisResult score(Article article) {
        if (article == null || article.wordCount() <= 0) {
            return new AxisResult(getId(), getDisplayName(), 0, "No text analyzed.", List.of());
        }
        String titlePart = "";
        if (article.title() != null) {
            titlePart = article.title() + "\n";
        }
        String bodyPart = "";
        if (article.cleanText() != null) {
            bodyPart = article.cleanText();
        }
        String text = titlePart + bodyPart;
        Set<String> matched = new LinkedHashSet<>();

        int contrastHits = countPhraseOccurrences(text, CONTRAST_MARKERS, matched);
        int hedgeHits = countPhraseOccurrences(text, HEDGE_WORDS, matched);

        double rawPoints = (contrastHits * 2.5) + (hedgeHits * 1.4);
        double density = densityPer100Words(rawPoints, article.wordCount());
        double finalScore = roundAndClamp(density * 11.0);

        String explanation = String.format(Locale.ROOT,
                "Contrast/counterview cues: %d · Hedging qualifiers: %d (%.1f pts/100w -> %.0f/100)",
                contrastHits, hedgeHits, density, finalScore);

        return new AxisResult(getId(), getDisplayName(), finalScore, explanation, List.copyOf(matched));
    }
}
