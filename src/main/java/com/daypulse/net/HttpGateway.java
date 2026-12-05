package com.daypulse.net;

import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.util.Collections;
import java.util.Map;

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

    void setSimulatedOffline(boolean offline);

    boolean isSimulatedOffline();
}
