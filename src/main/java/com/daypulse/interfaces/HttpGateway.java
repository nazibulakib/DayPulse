package com.daypulse.interfaces;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import com.daypulse.model.HttpResponseData;

/**
 * Abstraction for idempotent HTTP GET requests so services can use either live HTTP
 * or deterministic test doubles without touching networking APIs directly.
 */
public interface HttpGateway {

    String USER_AGENT = "DayPulse/1.0 (university project)";

    default HttpResponseData get(String url) throws NetworkUnavailableException, ParseFailedException {
        return get(url, Collections.emptyMap());
    }

    HttpResponseData get(String url, Map<String, String> headers)
            throws NetworkUnavailableException, ParseFailedException;

    default byte[] getBytes(String url) throws NetworkUnavailableException, ParseFailedException {
        return get(url).body().getBytes(StandardCharsets.UTF_8);
    }

    void setSimulatedOffline(boolean offline);

    boolean isSimulatedOffline();
}
