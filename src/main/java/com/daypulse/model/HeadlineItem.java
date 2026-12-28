package com.daypulse.model;

import java.time.Instant;

/**
 * Single news/editorial headline normalized from an RSS 2.0 or Atom feed.
 */
public record HeadlineItem(
        String title,
        String link,
        String summary,
        String sourceName,
        String region,
        Instant publishedAt) {
}
