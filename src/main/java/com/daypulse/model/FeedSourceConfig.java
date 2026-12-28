package com.daypulse.model;

/**
 * Configurable RSS/Atom feed definition loaded from {@code ~/.daypulse/feeds.json}
 * or bundled {@code /data/feeds.json}.
 */
public record FeedSourceConfig(
        String id,
        String name,
        String region,
        String url) {
}
