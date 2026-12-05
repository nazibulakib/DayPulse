package com.daypulse.ui;

import javafx.scene.text.Font;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Loads bundled SIL-OFL static TrueType fonts ({@code Inter} and {@code Source Serif 4})
 * from classpath resources so JavaFX CSS and Canvas rendering use consistent typography.
 */
public final class FontLoader {

    private static final Logger LOG = Logger.getLogger(FontLoader.class.getName());

    private static final String[] BUNDLED_FONTS = {
            "/fonts/Inter-Regular.ttf",
            "/fonts/Inter-Medium.ttf",
            "/fonts/Inter-SemiBold.ttf",
            "/fonts/Inter-Bold.ttf",
            "/fonts/SourceSerif4-Regular.ttf",
            "/fonts/SourceSerif4-Semibold.ttf",
            "/fonts/SourceSerif4-Bold.ttf"
    };

    private FontLoader() {
    }

    /**
     * Loads all bundled UI and editorial serif fonts into the JavaFX font registry.
     *
     * @return list of successfully loaded font family names
     */
    public static List<String> loadBundledFonts() {
        List<String> loadedFamilies = new ArrayList<>();
        for (String path : BUNDLED_FONTS) {
            try (InputStream stream = FontLoader.class.getResourceAsStream(path)) {
                if (stream == null) {
                    LOG.warning("Bundled font resource not found: " + path);
                    continue;
                }
                Font font = Font.loadFont(stream, 14);
                if (font != null) {
                    loadedFamilies.add(font.getFamily() + " (" + font.getName() + ")");
                } else {
                    LOG.warning("JavaFX failed to parse font: " + path);
                }
            } catch (Exception ex) {
                LOG.warning("Error loading bundled font " + path + ": " + ex.getMessage());
            }
        }
        LOG.info("Loaded fonts: " + loadedFamilies);
        return loadedFamilies;
    }
}
