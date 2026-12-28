package com.daypulse.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.model.Article;

/**
 * Extracts up to N prominent named-entity candidates from an {@link Article}
 * using a multi-word capitalized-phrase heuristic for Wikipedia context cards.
 */
public final class EntityExtractor {

    private static final Pattern PHRASE_PATTERN = Pattern.compile(
            "\\b([A-Z][a-zA-Z0-9'-]{1,}(?:\\s+(?:of|the|and|for|in)?\\s*[A-Z][a-zA-Z0-9'-]{1,}){0,3})\\b");

    private static final Set<String> NON_ENTITY_WORDS = Set.of(
            "the", "a", "an", "this", "that", "these", "those", "however", "meanwhile",
            "although", "according", "because", "while", "when", "where", "after", "before",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
            "january", "february", "march", "april", "may", "june", "july", "august",
            "september", "october", "november", "december", "today", "yesterday", "tomorrow",
            "but", "and", "also", "some", "many", "most", "several", "officials", "critics",
            "supporters", "researchers", "engineers", "reporters", "spokesperson");

    private EntityExtractor() {
    }

    public static List<String> extractTopEntities(Article article, int maxCount) {
        if (article == null || maxCount <= 0) {
            return List.of();
        }
        Map<String, Integer> scores = new LinkedHashMap<>();
        String title = article.title();
        if (title == null) {
            title = "";
        }
        String text = article.cleanText();
        if (text == null) {
            text = "";
        }

        collectCandidates(title, 4, scores, true);
        collectCandidates(text, 2, scores, false);

        List<Map.Entry<String, Integer>> entries = new ArrayList<>(scores.entrySet());
        entries.sort(new Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });
        List<String> top = new ArrayList<>();
        int limit = Math.min(maxCount, entries.size());
        for (int i = 0; i < limit; i++) {
            top.add(entries.get(i).getKey());
        }
        return List.copyOf(top);
    }

    private static void collectCandidates(
            String input,
            int baseWeight,
            Map<String, Integer> scores,
            boolean fromTitle) {
        if (input == null || input.isBlank()) {
            return;
        }
        Matcher m = PHRASE_PATTERN.matcher(input);
        while (m.find()) {
            String candidate = m.group(1).replaceAll("\\s+", " ").trim();
            if (candidate.length() < 3) {
                continue;
            }
            String lower = candidate.toLowerCase(Locale.ROOT);
            boolean singleWord = !candidate.contains(" ");
            if (singleWord && NON_ENTITY_WORDS.contains(lower)) {
                continue;
            }
            // Trim trailing connector words
            if (lower.endsWith(" of") || lower.endsWith(" the") || lower.endsWith(" and")) {
                continue;
            }
            // Strip leading honorifics like "Dr. Karim" -> "Karim" skipped unless multi-part entity
            if (candidate.startsWith("Dr.") || candidate.startsWith("Prof.") || candidate.startsWith("Mr.") || candidate.startsWith("Ms.")) {
                continue;
            }
            int pos = m.start();
            boolean midSentence = pos > 0 && input.charAt(pos - 1) != '.' && input.charAt(pos - 1) != '!' && input.charAt(pos - 1) != '?';
            int multiWordBonus = 3;
            if (singleWord) {
                multiWordBonus = 0;
            }
            int positionBonus = 0;
            if (fromTitle || midSentence) {
                positionBonus = 2;
            }
            int added = baseWeight + multiWordBonus + positionBonus;
            Integer prev = scores.get(candidate);
            if (prev == null) {
                scores.put(candidate, added);
            } else {
                scores.put(candidate, prev + added);
            }
        }
    }
}
