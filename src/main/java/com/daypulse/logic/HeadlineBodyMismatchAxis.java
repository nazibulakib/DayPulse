package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

/**
 * {@link AnalysisAxis} measuring divergence between headline keyword promises and the body text.
 * Higher scores indicate more headline words absent from the body or buried deep past the lead.
 */
public class HeadlineBodyMismatchAxis extends AnalysisAxis {

    private static final Set<String> STOPWORDS = Set.of(
            "the", "a", "an", "in", "on", "at", "to", "for", "of", "and", "or", "with",
            "from", "by", "is", "are", "was", "were", "be", "been", "as", "that", "this",
            "after", "before", "over", "under", "into", "about", "how", "why", "what",
            "when", "where", "who", "new", "says", "said", "report", "reports", "amid",
            "heres", "will", "more", "may", "might", "could");

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9]{2,}");

    public HeadlineBodyMismatchAxis() {
        super(
                "headline-mismatch",
                "Headline–Body Mismatch",
                "Measures how closely key headline terms appear in the opening paragraphs and article body.");
    }

    @Override
    public AxisResult score(Article article) {
        if (article == null || article.title() == null || article.title().isBlank() || article.wordCount() <= 0) {
            return new AxisResult(getId(), getDisplayName(), 0, "Insufficient text to compare headline.", List.of());
        }
        List<String> keywords = extractKeywords(article.title());
        if (keywords.isEmpty()) {
            return new AxisResult(getId(), getDisplayName(), 0, "Headline had no distinct content words.", List.of());
        }

        String bodyRaw = article.cleanText();
        if (bodyRaw == null) {
            bodyRaw = "";
        }
        String bodyLower = bodyRaw.toLowerCase(Locale.ROOT);
        String leadLower = bodyLower;
        if (!article.paragraphs().isEmpty()) {
            leadLower = article.paragraphs().get(0).toLowerCase(Locale.ROOT);
        }

        List<String> matchedInBody = new ArrayList<>();
        List<String> missingFromBody = new ArrayList<>();
        int leadHits = 0;

        for (String kw : keywords) {
            if (containsStemMatch(bodyLower, kw)) {
                matchedInBody.add(kw);
                if (containsStemMatch(leadLower, kw)) {
                    leadHits++;
                }
            } else {
                missingFromBody.add(kw);
            }
        }

        double missingRatio = missingFromBody.size() / (double) keywords.size();
        double hookPenalty = 0.0;
        if (article.title().contains("?") && missingRatio > 0) {
            hookPenalty = 15.0;
        }
        double buriedPenalty = 0.0;
        if (leadHits == 0 && !matchedInBody.isEmpty()) {
            buriedPenalty = 15.0;
        }

        double finalScore = roundAndClamp(missingRatio * 85.0 + hookPenalty + buriedPenalty);
        String detail;
        if (missingFromBody.isEmpty()) {
            detail = String.format(Locale.ROOT,
                    "All %d/%d headline terms appear in the body (%d in lead paragraph) -> %.0f/100",
                    matchedInBody.size(), keywords.size(), leadHits, finalScore);
        } else {
            detail = String.format(Locale.ROOT,
                    "%d/%d headline keywords grounded in body; missing: [%s] -> %.0f/100",
                    matchedInBody.size(), keywords.size(), String.join(", ", missingFromBody), finalScore);
        }

        return new AxisResult(getId(), getDisplayName(), finalScore, detail, matchedInBody);
    }

    private static List<String> extractKeywords(String headline) {
        List<String> list = new ArrayList<>();
        Matcher m = TOKEN.matcher(headline.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String w = m.group();
            if (!STOPWORDS.contains(w) && w.length() >= 3) {
                list.add(w);
            }
        }
        return list;
    }

    private static boolean containsStemMatch(String textLower, String keyword) {
        if (textLower.contains(keyword)) {
            return true;
        }
        if (keyword.length() >= 5) {
            return textLower.contains(keyword.substring(0, 5));
        }
        return false;
    }
}
