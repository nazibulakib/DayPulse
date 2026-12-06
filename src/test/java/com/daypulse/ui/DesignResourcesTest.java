package com.daypulse.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DesignResourcesTest {

    private static final List<String> REQUIRED_RESOURCES = List.of(
            "/css/base.css",
            "/css/dark.css",
            "/css/light.css",
            "/css/components.css",
            "/web/digest-placeholder.html",
            "/web/digest.css",
            "/web/print.css",
            "/fonts/Inter-Regular.ttf",
            "/fonts/Inter-Medium.ttf",
            "/fonts/Inter-SemiBold.ttf",
            "/fonts/Inter-Bold.ttf",
            "/fonts/Inter-OFL.txt",
            "/fonts/SourceSerif4-Regular.ttf",
            "/fonts/SourceSerif4-Semibold.ttf",
            "/fonts/SourceSerif4-Bold.ttf",
            "/fonts/SourceSerif4-OFL.txt",
            "/licenses/LUCIDE_LICENSE.txt",
            "/images/icon/daypulse-icon.png",
            "/images/icon/daypulse-icon.svg",
            "/data/beverages.json",
            "/data/mood-tags.json",
            "/data/substitutions.json",
            "/data/nutrition-ref.json",
            "/data/curated-stations.json",
            "/data/feeds.json",
            "/data/emotion-lexicon.json",
            "/audio/chime.wav"
    );

    @Test
    void allBundledDesignResourcesExistAndAreNonEmpty() throws IOException {
        for (String path : REQUIRED_RESOURCES) {
            try (InputStream stream = DesignResourcesTest.class.getResourceAsStream(path)) {
                assertNotNull(stream, "Missing resource: " + path);
                byte[] bytes = stream.readAllBytes();
                assertTrue(bytes.length > 0, "Empty resource: " + path);
            }
        }
    }
}
