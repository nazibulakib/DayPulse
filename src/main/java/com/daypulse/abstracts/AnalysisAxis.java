package com.daypulse.abstracts;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.model.Article;

/**
 * Abstract base class defining a single writing-style dimension in VeriRead's Language Signals X-Ray.
 * Subclasses compute a non-judgmental {@code 0–100} signal score together with explainable rationale
 * and exact matched phrases for interactive article highlighting.
 */
public abstract class AnalysisAxis {

    public record AxisResult(
            String axisId,
            String displayName,
            double score,
            String explanation,
            List<String> matchedPhrases) {

        public AxisResult {
            score = Math.max(0.0, Math.min(100.0, score));
            if (matchedPhrases == null) {
                matchedPhrases = List.of();
            } else {
                matchedPhrases = List.copyOf(matchedPhrases);
            }
        }
    }

    private final String id;
    private final String displayName;
    private final String shortDescription;

    protected AnalysisAxis(String id, String displayName, String shortDescription) {
        this.id = id;
        this.displayName = displayName;
        this.shortDescription = shortDescription;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getShortDescription() {
        return shortDescription;
    }

    public abstract AxisResult score(Article article);

    protected static double densityPer100Words(double weightedHits, int wordCount) {
        double perHundredDivisor = Math.max(0.5, wordCount / 100.0);
        return weightedHits / perHundredDivisor;
    }

    protected static double roundAndClamp(double rawScore) {
        double clamped = Math.max(0.0, Math.min(100.0, rawScore));
        return Math.round(clamped * 10.0) / 10.0;
    }

    protected static List<String> findWholePhraseMatches(String text, Collection<String> phrases, Set<String> outUniqueLower) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        Set<String> orderedHits = new LinkedHashSet<>();
        int count = 0;
        for (String phrase : phrases) {
            if (phrase == null || phrase.isBlank()) {
                continue;
            }
            String cleanPhrase = phrase.trim().toLowerCase(Locale.ROOT);
            Pattern p = Pattern.compile("\\b" + Pattern.quote(cleanPhrase) + "\\b", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(lower);
            while (m.find()) {
                orderedHits.add(text.substring(m.start(), m.end()));
                if (outUniqueLower != null) {
                    outUniqueLower.add(cleanPhrase);
                }
                count++;
                if (count > 200) {
                    break;
                }
            }
        }
        return List.copyOf(orderedHits);
    }

    protected static int countPhraseOccurrences(String text, Collection<String> phrases, Set<String> matchedCollector) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int total = 0;
        for (String phrase : phrases) {
            Pattern p = Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(text);
            while (m.find()) {
                total++;
                if (matchedCollector != null) {
                    matchedCollector.add(text.substring(m.start(), m.end()));
                }
            }
        }
        return total;
    }
}
