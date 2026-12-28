package com.daypulse.fetcher;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;

/**
 * Deterministic in-memory {@link HttpGateway} test double.
 */
public class FakeHttpGateway implements HttpGateway {

    private final Map<String, HttpResponseData> responses = new ConcurrentHashMap<>();
    private final Map<String, byte[]> binaryResponses = new ConcurrentHashMap<>();
    private final Map<String, Exception> failures = new ConcurrentHashMap<>();
    private final List<String> requestedUrls = Collections.synchronizedList(new ArrayList<>());
    private final AtomicBoolean simulatedOffline = new AtomicBoolean(false);

    public FakeHttpGateway stubOk(String url, String body) {
        responses.put(url, new HttpResponseData(200, Map.of(), body));
        failures.remove(url);
        return this;
    }

    public FakeHttpGateway stubStatus(String url, int statusCode, String body) {
        responses.put(url, new HttpResponseData(statusCode, Map.of(), body));
        failures.remove(url);
        return this;
    }

    public FakeHttpGateway stubBytes(String url, byte[] payload) {
        binaryResponses.put(url, payload);
        failures.remove(url);
        return this;
    }

    public FakeHttpGateway stubFailure(String url, Exception ex) {
        failures.put(url, ex);
        responses.remove(url);
        return this;
    }

    public List<String> getRequestedUrls() {
        return List.copyOf(requestedUrls);
    }

    @Override
    public HttpResponseData get(String url, Map<String, String> headers)
            throws NetworkUnavailableException, ParseFailedException {
        requestedUrls.add(url);
        if (simulatedOffline.get()) {
            throw new NetworkUnavailableException("Offline mode is active.");
        }
        Exception failure = failures.get(url);
        if (failure instanceof NetworkUnavailableException netEx) {
            throw netEx;
        }
        if (failure instanceof ParseFailedException parseEx) {
            throw parseEx;
        }
        HttpResponseData data = responses.get(url);
        if (data == null) {
            throw new NetworkUnavailableException("No stub registered for " + url);
        }
        return data;
    }

    @Override
    public byte[] getBytes(String url) throws NetworkUnavailableException, ParseFailedException {
        requestedUrls.add(url);
        if (simulatedOffline.get()) {
            throw new NetworkUnavailableException("Offline mode is active.");
        }
        Exception failure = failures.get(url);
        if (failure instanceof NetworkUnavailableException netEx) {
            throw netEx;
        }
        if (failure instanceof ParseFailedException parseEx) {
            throw parseEx;
        }
        byte[] bytes = binaryResponses.get(url);
        if (bytes != null) {
            return bytes;
        }
        HttpResponseData data = responses.get(url);
        if (data == null) {
            throw new NetworkUnavailableException("No stub registered for " + url);
        }
        return data.body().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public void setSimulatedOffline(boolean offline) {
        simulatedOffline.set(offline);
    }

    @Override
    public boolean isSimulatedOffline() {
        return simulatedOffline.get();
    }
}
