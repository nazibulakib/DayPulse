package com.daypulse.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

/**
 * {@link AnalysisAxis} measuring high-arousal emotional diction weighted by the bundled
 * {@code /data/emotion-lexicon.json} table per 100 words.
 */
public class EmotionalIntensityAxis extends AnalysisAxis {

    private static final Logger LOG = Logger.getLogger(EmotionalIntensityAxis.class.getName());
    private static final String RESOURCE_PATH = "/data/emotion-lexicon.json";
    private static final Pattern WORD_PATTERN = Pattern.compile("[A-Za-z][A-Za-z'-]*");

    private final Map<String, Integer> lexiconWeights;

    public EmotionalIntensityAxis() {
        this(EmotionalIntensityAxis.class.getResourceAsStream(RESOURCE_PATH));
    }

    public EmotionalIntensityAxis(InputStream customStream) {
        super(
                "emotional-intensity",
                "Emotional Intensity",
                "Measures concentration of high-arousal emotion words using our weighted local lexicon.");
        this.lexiconWeights = loadLexicon(customStream);
    }

    @Override
    public AxisResult score(Article article) {
        if (article == null || article.wordCount() <= 0) {
            return new AxisResult(getId(), getDisplayName(), 0, "No text analyzed.", List.of());
        }
        Set<String> matched = new LinkedHashSet<>();
        double totalWeight = 0.0;
        int hitCount = 0;

        String titleText = "";
        if (article.title() != null) {
            titleText = article.title();
        }
        Matcher headM = WORD_PATTERN.matcher(titleText);
        while (headM.find()) {
            String raw = headM.group();
            Integer w = lexiconWeights.get(raw.toLowerCase(Locale.ROOT));
            if (w != null) {
                totalWeight += w * 1.5;
                hitCount++;
                matched.add(raw);
            }
        }

        String bodyText = "";
        if (article.cleanText() != null) {
            bodyText = article.cleanText();
        }
        Matcher bodyM = WORD_PATTERN.matcher(bodyText);
        while (bodyM.find()) {
            String raw = bodyM.group();
            Integer w = lexiconWeights.get(raw.toLowerCase(Locale.ROOT));
            if (w != null) {
                totalWeight += w;
                hitCount++;
                matched.add(raw);
            }
        }

        double density = densityPer100Words(totalWeight, article.wordCount());
        double finalScore = roundAndClamp(density * 9.0);
        String explanation = String.format(Locale.ROOT,
                "Matched %d weighted emotion words (total weight %.1f across %d words -> %.0f/100)",
                hitCount, totalWeight, article.wordCount(), finalScore);

        return new AxisResult(getId(), getDisplayName(), finalScore, explanation, List.copyOf(matched));
    }

    private static Map<String, Integer> loadLexicon(InputStream stream) {
        if (stream == null) {
            LOG.warning("Emotion lexicon stream was null.");
            return Map.of();
        }
        Map<String, Integer> weights = new LinkedHashMap<>();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (root.has("words") && root.get("words").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("words")) {
                    if (!el.isJsonObject()) {
                        continue;
                    }
                    JsonObject obj = el.getAsJsonObject();
                    String term = obj.get("term").getAsString().trim().toLowerCase(Locale.ROOT);
                    int weight = obj.get("weight").getAsInt();
                    weights.put(term, Math.max(1, Math.min(3, weight)));
                }
            }
        } catch (Exception ex) {
            LOG.warning("Failed loading emotion lexicon: " + ex.getMessage());
        }
        return Map.copyOf(weights);
    }
}
