package com.daypulse.model;

import java.util.List;
import java.util.Map;

/**
 * Immutable HTTP response snapshot returned by {@link HttpGateway}.
 */
public record HttpResponseData(
        int statusCode,
        Map<String, List<String>> headers,
        String body) {

    public boolean isSuccess() {
        return statusCode >= 200 && statusCode < 300;
    }
}
