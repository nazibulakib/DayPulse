package com.daypulse.model;

/**
 * Suggested ambient music mood returned by {@link MoodMapper}.
 */
public record MoodProfile(
        String primaryTag,
        String displayLabel,
        String reason) {
}
