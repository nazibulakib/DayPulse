package com.daypulse.vitality;

import com.daypulse.data.AtomicFiles;
import com.daypulse.util.VaultException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads the editable beverage catalog from {@code ~/.daypulse/beverages.json}
 * (seeded automatically from {@code /data/beverages.json}) into polymorphic {@link Beverage} instances.
 */
public class BeverageCatalog {

    private static final Logger LOG = Logger.getLogger(BeverageCatalog.class.getName());
    private static final String BUNDLED_RESOURCE = "/data/beverages.json";

    private final Path userCatalogPath;

    public BeverageCatalog(Path vaultRoot) {
        this.userCatalogPath = vaultRoot != null ? vaultRoot.resolve("beverages.json") : null;
    }

    public List<Beverage> loadCatalog() {
        String json = loadRawJson();
        return parseCatalog(json);
    }

    public static List<Beverage> parseCatalog(String json) {
        List<Beverage> list = new ArrayList<>();
        try {
            JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
            for (JsonElement elem : arr) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String type = obj.has("type") ? obj.get("type").getAsString() : "CUSTOM";
                String name = obj.has("name") ? obj.get("name").getAsString() : "Custom drink";
                double mg = obj.has("defaultMg") ? obj.get("defaultMg").getAsDouble() : 80.0;
                String serving = obj.has("serving") ? obj.get("serving").getAsString() : "1 serving";
                list.add(instantiate(type, name, mg, serving));
            }
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Failed parsing beverage catalog, using built-in defaults", ex);
        }
        if (list.isEmpty()) {
            return defaultFallback();
        }
        return List.copyOf(list);
    }

    private static Beverage instantiate(String type, String name, double mg, String serving) {
        return switch (type.trim().toUpperCase(Locale.ROOT)) {
            case "TEA" -> new Tea(name, mg, serving);
            case "ESPRESSO" -> new Espresso(name, mg, serving);
            case "ICED_COFFEE" -> new IcedCoffee(name, mg, serving);
            case "ENERGY_DRINK" -> new EnergyDrink(name, mg, serving);
            default -> new CustomDrink(name, mg, serving);
        };
    }

    private String loadRawJson() {
        if (userCatalogPath != null) {
            if (!Files.exists(userCatalogPath)) {
                seedUserCatalog();
            }
            if (Files.exists(userCatalogPath)) {
                try {
                    return AtomicFiles.readString(userCatalogPath);
                } catch (VaultException ex) {
                    LOG.log(Level.WARNING, "Could not read user beverages.json; using bundled catalog", ex);
                }
            }
        }
        return readBundledResource();
    }

    private void seedUserCatalog() {
        String bundled = readBundledResource();
        if (bundled.isBlank()) {
            return;
        }
        try {
            AtomicFiles.writeAtomic(userCatalogPath, bundled);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Could not seed beverages.json in vault", ex);
        }
    }

    private static String readBundledResource() {
        try (InputStream stream = BeverageCatalog.class.getResourceAsStream(BUNDLED_RESOURCE)) {
            if (stream == null) {
                return "[]";
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "[]";
        }
    }

    private static List<Beverage> defaultFallback() {
        return List.of(
                new Tea("Tea", 45, "1 cup"),
                new Espresso("Espresso shot", 65, "1 shot"),
                new IcedCoffee("Iced coffee", 120, "1 tall glass"),
                new EnergyDrink("Energy drink", 160, "1 can"),
                new CustomDrink("Custom drink", 80, "Custom")
        );
    }
}
