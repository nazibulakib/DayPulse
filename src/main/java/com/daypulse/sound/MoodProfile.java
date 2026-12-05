package com.daypulse.sound;

/**
 * Suggested ambient music mood returned by {@link MoodMapper}.
 */
public record MoodProfile(
        String primaryTag,
        String displayLabel,
        String reason) {
}
