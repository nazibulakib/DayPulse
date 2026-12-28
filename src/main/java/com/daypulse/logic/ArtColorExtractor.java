package com.daypulse.logic;

import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.paint.Color;

/**
 * Extracts vibrant dominant accent colors from album art via {@link PixelReader} sampling
 * and provides deterministic title-hash gradient pairs when no artwork image is available.
 */
public final class ArtColorExtractor {

    private static final Color[][] FALLBACK_PALETTES = {
            { Color.web("#6366F1"), Color.web("#EC4899") },
            { Color.web("#0EA5E9"), Color.web("#14B8A6") },
            { Color.web("#F59E0B"), Color.web("#F43F5E") },
            { Color.web("#8B5CF6"), Color.web("#06B6D4") },
            { Color.web("#10B981"), Color.web("#3B82F6") },
            { Color.web("#FB7185"), Color.web("#A855F7") }
    };

    private ArtColorExtractor() {
    }

    /**
     * Samples up to 16x16 grid points from {@code image}, ignoring near-black, near-white,
     * transparent, and desaturated pixels, and returns a vivid accent color.
     */
    public static Color extractAccent(Image image, String fallbackSeed) {
        Color[] fallback = gradientPair(fallbackSeed);
        if (image == null || image.isError() || image.getWidth() < 1 || image.getHeight() < 1) {
            return fallback[0];
        }
        PixelReader reader = image.getPixelReader();
        if (reader == null) {
            return fallback[0];
        }

        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int stepX = Math.max(1, width / 16);
        int stepY = Math.max(1, height / 16);

        double weightedR = 0;
        double weightedG = 0;
        double weightedB = 0;
        double totalWeight = 0;

        for (int y = 0; y < height; y += stepY) {
            for (int x = 0; x < width; x += stepX) {
                Color c = reader.getColor(x, y);
                if (c.getOpacity() < 0.5) {
                    continue;
                }
                double sat = c.getSaturation();
                double bri = c.getBrightness();
                if (bri < 0.14 || bri > 0.94 || sat < 0.18) {
                    continue;
                }
                double weight = sat * (0.4 + 0.6 * (1.0 - Math.abs(bri - 0.55)));
                weightedR += c.getRed() * weight;
                weightedG += c.getGreen() * weight;
                weightedB += c.getBlue() * weight;
                totalWeight += weight;
            }
        }

        if (totalWeight <= 0.0) {
            return fallback[0];
        }
        Color avg = new Color(
                clamp01(weightedR / totalWeight),
                clamp01(weightedG / totalWeight),
                clamp01(weightedB / totalWeight),
                1.0);
        // Ensure lively saturation and readable brightness on glass cards.
        double targetSat = Math.max(0.45, Math.min(0.88, avg.getSaturation()));
        double targetBri = Math.max(0.58, Math.min(0.92, avg.getBrightness()));
        return Color.hsb(avg.getHue(), targetSat, targetBri);
    }

    /**
     * Returns a deterministic pair of gradient colors derived from the track title/seed.
     */
    public static Color[] gradientPair(String seed) {
        String safe = seed;
        if (safe == null) {
            safe = "DayPulse";
        }
        int idx = Math.floorMod(safe.hashCode(), FALLBACK_PALETTES.length);
        Color[] base = FALLBACK_PALETTES[idx];
        return new Color[] { base[0], base[1] };
    }

    public static String toCssRgba(Color color, double alpha) {
        int r = (int) Math.round(color.getRed() * 255);
        int g = (int) Math.round(color.getGreen() * 255);
        int b = (int) Math.round(color.getBlue() * 255);
        return String.format(java.util.Locale.ROOT, "rgba(%d, %d, %d, %.3f)", r, g, b, clamp01(alpha));
    }

    private static double clamp01(double val) {
        return Math.max(0.0, Math.min(1.0, val));
    }
}
