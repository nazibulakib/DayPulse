package com.daypulse.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import com.daypulse.model.CookingUnit;
import com.daypulse.model.Ingredient;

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
        RuleEntry matched = null;
        for (int i = 0; i < rules.size(); i++) {
            RuleEntry rule = rules.get(i);
            if (matchesIngredientName(ingLower, rule.target())) {
                if (matched == null || rule.target().length() > matched.target().length()) {
                    matched = rule;
                }
            }
        }

        if (matched == null) {
            return List.of();
        }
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
        List<String> targets = new ArrayList<>(rules.size());
        for (int i = 0; i < rules.size(); i++) {
            targets.add(rules.get(i).target());
        }
        Collections.sort(targets);
        return List.copyOf(targets);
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
        String unitLabel = "";
        if (unit != null) {
            unitLabel = unit.formatForQuantity(scaledQty);
        }
        String combined = (qtyStr + " " + unitLabel).trim();
        if (combined.isEmpty()) {
            return hint;
        }
        return combined + " (" + hint + ")";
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
                        double mult = 1.0;
                        if (optObj.has("multiplier")) {
                            mult = optObj.get("multiplier").getAsDouble();
                        }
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
        if (obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString().trim();
        }
        return "";
    }
}
