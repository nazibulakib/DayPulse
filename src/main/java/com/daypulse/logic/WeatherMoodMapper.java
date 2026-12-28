package com.daypulse.logic;

import com.daypulse.model.SkyPhase;
import com.daypulse.model.WeatherCondition;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import com.daypulse.interfaces.MoodMapper;
import com.daypulse.model.MoodProfile;

/**
 * Data-driven {@link MoodMapper} strategy loaded from {@code /data/mood-tags.json}.
 * Falls back safely to built-in mood pairings if the resource is missing or malformed.
 */
public class WeatherMoodMapper implements MoodMapper {

    private static final Logger LOG = Logger.getLogger(WeatherMoodMapper.class.getName());
    private static final String RESOURCE_PATH = "/data/mood-tags.json";

    private final Map<String, MoodProfile> moodByKey;

    public WeatherMoodMapper() {
        this(loadFromResource());
    }

    public WeatherMoodMapper(InputStream stream) {
        this(parseMoodMap(stream));
    }

    private WeatherMoodMapper(Map<String, MoodProfile> moodByKey) {
        Map<String, MoodProfile> merged = defaultMoods();
        if (moodByKey != null) {
            merged.putAll(moodByKey);
        }
        this.moodByKey = Map.copyOf(merged);
    }

    @Override
    public MoodProfile mapMood(WeatherCondition condition, SkyPhase phase) {
        if (condition != null && condition.isRainy()) {
            return moodByKey.get("rain");
        }
        if (phase == SkyPhase.NIGHT || phase == SkyPhase.DUSK) {
            return moodByKey.get("night");
        }
        if (condition == WeatherCondition.OVERCAST || condition == WeatherCondition.FOG) {
            return moodByKey.get("overcast");
        }
        if (phase == SkyPhase.DAWN || phase == SkyPhase.DAY) {
            return moodByKey.get("daylight");
        }
        return moodByKey.get("golden");
    }

    private static Map<String, MoodProfile> loadFromResource() {
        try (InputStream in = WeatherMoodMapper.class.getResourceAsStream(RESOURCE_PATH)) {
            if (in == null) {
                LOG.warning("Mood map resource not found at " + RESOURCE_PATH + "; using defaults.");
                return Map.of();
            }
            return parseMoodMap(in);
        } catch (IOException ex) {
            LOG.warning("Failed closing mood map stream: " + ex.getMessage());
            return Map.of();
        }
    }

    private static Map<String, MoodProfile> parseMoodMap(InputStream stream) {
        if (stream == null) {
            return Map.of();
        }
        Map<String, MoodProfile> result = new HashMap<>();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                return Map.of();
            }
            JsonObject root = parsed.getAsJsonObject();
            for (String key : root.keySet()) {
                JsonElement entry = root.get(key);
                if (entry == null || !entry.isJsonObject()) {
                    continue;
                }
                JsonObject obj = entry.getAsJsonObject();
                String tag = getString(obj, "tag");
                String label = getString(obj, "label");
                String reason = getString(obj, "reason");
                if (!tag.isBlank() && !label.isBlank()) {
                    result.put(key, new MoodProfile(tag, label, reason));
                }
            }
        } catch (Exception ex) {
            LOG.warning("Failed parsing mood tags JSON: " + ex.getMessage());
        }
        return result;
    }

    private static String getString(JsonObject obj, String member) {
        if (!obj.has(member) || obj.get(member).isJsonNull()) {
            return "";
        }
        return obj.get(member).getAsString().trim();
    }

    private static Map<String, MoodProfile> defaultMoods() {
        Map<String, MoodProfile> defaults = new HashMap<>();
        defaults.put("rain", new MoodProfile("lofi", "Lo-fi / Chill", "Rainy skies match warm lo-fi beats"));
        defaults.put("night", new MoodProfile("ambient", "Ambient / Sleep", "Evening calm suits slow ambient textures"));
        defaults.put("overcast", new MoodProfile("chill", "Downtempo / Focus", "Overcast skies pair well with steady downtempo"));
        defaults.put("daylight", new MoodProfile("acoustic", "Acoustic / Upbeat", "Bright skies invite warm acoustic energy"));
        defaults.put("golden", new MoodProfile("chill", "Golden Hour Chill", "Soft instrumental grooves for sunset"));
        return defaults;
    }
}
