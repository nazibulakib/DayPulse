package com.daypulse.model;

/**
 * Immutable summary block contributed by a workspace module to the Daily Life Digest.
 */
public record DigestSection(
        String id,
        String title,
        String accentHex,
        String summaryHtml,
        String plainSummary,
        int order) {
}
