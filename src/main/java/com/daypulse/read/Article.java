package com.daypulse.read;

import java.util.List;

/**
 * Cleanly extracted editorial or news article parsed from JSON-LD {@code NewsArticle},
 * Open Graph + semantic tags, or paragraph-density heuristics.
 */
public record Article(
        String url,
        String title,
        String byline,
        String sourceName,
        String publishedLabel,
        List<String> paragraphs,
        String cleanText,
        int wordCount,
        int sourceLinkCount) {

    public Article {
        paragraphs = paragraphs == null ? List.of() : List.copyOf(paragraphs);
    }

    public int estimatedMinutesToRead() {
        return Math.max(1, (int) Math.ceil(wordCount / 225.0));
    }
}
