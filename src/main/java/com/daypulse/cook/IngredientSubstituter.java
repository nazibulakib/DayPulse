package com.daypulse.cook;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Curated culinary substitution engine backed by {@code /data/substitutions.json},
 * supporting dietary swaps (Vegan, Dairy-Free, Gluten-Free) and proportional scaling.
 */
public class IngredientSubstituter {

    public record SubstitutionOption(
            String matchedTarget,
            String substituteName,
            double multiplier,
            String scaledAmountPreview,
            String unitHint,
            List<String> tags,
            String note) {
    }

    private record RuleEntry(
            String target,
            List<RuleOptionRaw> options) {
    }

    private record RuleOptionRaw(
            String substitute,
            double multiplier,
            String unitHint,
            List<String> tags,
            String note) {
    }

    private static final Logger LOG = Logger.getLogger(IngredientSubstituter.class.getName());
    private static final String RESOURCE_PATH = "/data/substitutions.json";

    private final List<RuleEntry> rules;

    public IngredientSubstituter() {
        this(IngredientSubstituter.class.getResourceAsStream(RESOURCE_PATH));
    }

    public IngredientSubstituter(InputStream customStream) {
        this.rules = loadRules(customStream);
    }

    /**
     * Finds substitution candidates matching the ingredient name (longest target keyword wins)
     * and scales suggested amounts when numeric quantities are present.
     */
    public List<SubstitutionOption> findSubstitutions(Ingredient ingredient) {
        if (ingredient == null || ingredient.name() == null || ingredient.name().isBlank()) {
            return List.of();
        }
        String ingLower = ingredient.name().toLowerCase(Locale.ROOT);
        Optional<RuleEntry> bestMatch = rules.stream()
                .filter(rule -> matchesIngredientName(ingLower, rule.target()))
                .max(Comparator.comparingInt(r -> r.target().length()));

        if (bestMatch.isEmpty()) {
            return List.of();
        }
        RuleEntry matched = bestMatch.get();
        List<SubstitutionOption> out = new ArrayList<>();
        for (RuleOptionRaw opt : matched.options()) {
            String preview = buildScaledPreview(ingredient, opt.multiplier(), opt.unitHint());
            out.add(new SubstitutionOption(
                    matched.target(),
                    opt.substitute(),
                    opt.multiplier(),
                    preview,
                    opt.unitHint(),
                    opt.tags(),
                    opt.note()));
        }
        return List.copyOf(out);
    }

    public List<SubstitutionOption> findByIngredientText(String text) {
        return findSubstitutions(IngredientParser.parseLine(text));
    }

    public List<String> getSupportedTargets() {
        return rules.stream().map(RuleEntry::target).sorted().toList();
    }

    private static boolean matchesIngredientName(String ingredientLower, String targetLower) {
        if (ingredientLower.contains(targetLower)) {
            return true;
        }
        if ("egg".equals(targetLower) && ingredientLower.matches(".*\\beggs?\\b.*")) {
            return true;
        }
        return false;
    }

    private static String buildScaledPreview(Ingredient ingredient, double multiplier, String hint) {
        if (!ingredient.hasNumericQuantity()) {
            return hint;
        }
        double scaledQty = ingredient.quantity() * multiplier;
        CookingUnit unit = ingredient.unit();
        String qtyStr = FractionFormatter.format(scaledQty, unit);
        String unitLabel = unit != null ? unit.formatForQuantity(scaledQty) : "";
        String combined = (qtyStr + " " + unitLabel).trim();
        return combined.isEmpty() ? hint : combined + " (" + hint + ")";
    }

    private static List<RuleEntry> loadRules(InputStream stream) {
        if (stream == null) {
            LOG.warning("Substitutions JSON stream was null.");
            return List.of();
        }
        List<RuleEntry> list = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) {
                return List.of();
            }
            for (JsonElement el : root.getAsJsonArray()) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject obj = el.getAsJsonObject();
                String target = getString(obj, "target").toLowerCase(Locale.ROOT);
                List<RuleOptionRaw> options = new ArrayList<>();
                if (obj.has("options") && obj.get("options").isJsonArray()) {
                    for (JsonElement optEl : obj.getAsJsonArray("options")) {
                        if (!optEl.isJsonObject()) {
                            continue;
                        }
                        JsonObject optObj = optEl.getAsJsonObject();
                        List<String> tags = new ArrayList<>();
                        if (optObj.has("tags") && optObj.get("tags").isJsonArray()) {
                            JsonArray arr = optObj.getAsJsonArray("tags");
                            for (JsonElement t : arr) {
                                tags.add(t.getAsString());
                            }
                        }
                        double mult = optObj.has("multiplier") ? optObj.get("multiplier").getAsDouble() : 1.0;
                        options.add(new RuleOptionRaw(
                                getString(optObj, "substitute"),
                                mult,
                                getString(optObj, "unitHint"),
                                List.copyOf(tags),
                                getString(optObj, "note")));
                    }
                }
                if (!target.isBlank() && !options.isEmpty()) {
                    list.add(new RuleEntry(target, List.copyOf(options)));
                }
            }
        } catch (Exception ex) {
            LOG.warning("Failed parsing substitutions JSON: " + ex.getMessage());
        }
        return List.copyOf(list);
    }

    private static String getString(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString().trim() : "";
    }
}
