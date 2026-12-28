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
 * {@link AnalysisAxis} quantifying explicit attribution markers per 100 words:
 * direct quotes, sourcing verbs/phrases, titled speakers, and reference links.
 */
public class AttributionAxis extends AnalysisAxis {

    private static final List<String> ATTRIBUTION_PHRASES = List.of(
            "according to", "researchers found", "study published", "university of",
            "ministry of", "officials said", "spokesperson", "data from", "report shows",
            "told reporters", "told the", "said in a statement", "confirmed that",
            "said", "stated", "noted", "explained", "reported", "announced", "cited");

    private static final List<String> SPEAKER_TITLES = List.of(
            "dr.", "prof.", "professor", "minister", "director", "chairperson", "analyst", "scientist");

    private static final Pattern DIRECT_QUOTE = Pattern.compile("[\"“]([^\"”]{8,140})[\"”]");

    public AttributionAxis() {
        super(
                "attribution",
                "Attribution",
                "Measures density of quoted speech, named speaker cues, attribution phrases, and outbound source links.");
    }

    @Override
    public AxisResult score(Article article) {
        if (article == null || article.wordCount() <= 0) {
            return new AxisResult(getId(), getDisplayName(), 0, "No text analyzed.", List.of());
        }
        String text = article.cleanText();
        if (text == null) {
            text = "";
        }
        Set<String> matched = new LinkedHashSet<>();

        int quoteCount = 0;
        Matcher qm = DIRECT_QUOTE.matcher(text);
        while (qm.find()) {
            quoteCount++;
            matched.add(qm.group(1).trim());
        }

        int phraseHits = countPhraseOccurrences(text, ATTRIBUTION_PHRASES, matched);
        int titleHits = countPhraseOccurrences(text, SPEAKER_TITLES, matched);
        int cappedLinks = Math.min(8, Math.max(0, article.sourceLinkCount()));

        double rawPoints = (quoteCount * 3.0) + (phraseHits * 1.5) + (titleHits * 1.4) + (cappedLinks * 0.6);
        double density = densityPer100Words(rawPoints, article.wordCount());
        double finalScore = roundAndClamp(density * 10.0);

        String explanation = String.format(Locale.ROOT,
                "Quotes: %d · Attribution cues: %d · Speaker titles: %d · Source links: %d -> %.0f/100",
                quoteCount, phraseHits, titleHits, article.sourceLinkCount(), finalScore);

        return new AxisResult(getId(), getDisplayName(), finalScore, explanation, List.copyOf(matched));
    }
}
