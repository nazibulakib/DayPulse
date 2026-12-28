package com.daypulse.model;

import java.time.Instant;

/**
 * Generic immutable wrapper stored by {@link CacheStore} along with fetch and expiry timestamps.
 *
 * @param <T> cached payload type
 */
public record CacheEntry<T>(
        T value,
        Instant fetchedAt,
        Instant expiresAt) {

    public boolean isFreshAt(Instant now) {
        return expiresAt != null && !now.isAfter(expiresAt);
    }
}
