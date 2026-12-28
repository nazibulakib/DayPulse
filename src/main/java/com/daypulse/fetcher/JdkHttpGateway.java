package com.daypulse.fetcher;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;

/**
 * Production {@link HttpGateway} backed by {@link HttpClient}.
 * Enforces http/https only, descriptive User-Agent, 10 s timeouts, max 5 redirects,
 * 2 retries with backoff for idempotent GETs, and a 3 MB response body size cap.
 */
public class JdkHttpGateway implements HttpGateway {

    private static final Logger LOG = Logger.getLogger(JdkHttpGateway.class.getName());

    public static final int MAX_BYTES = 3 * 1024 * 1024;
    public static final int MAX_REDIRECTS = 5;
    public static final int MAX_RETRIES = 2;
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration DEFAULT_BACKOFF = Duration.ofMillis(350);

    private final HttpClient client;
    private final Duration requestTimeout;
    private final Duration initialBackoff;
    private final int maxBytes;
    private final AtomicBoolean simulatedOffline = new AtomicBoolean(false);

    public JdkHttpGateway() {
        this(DEFAULT_TIMEOUT, DEFAULT_BACKOFF, MAX_BYTES);
    }

    public JdkHttpGateway(Duration timeout, Duration initialBackoff, int maxBytes) {
        this.requestTimeout = timeout;
        this.initialBackoff = initialBackoff;
        this.maxBytes = maxBytes;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public void setSimulatedOffline(boolean offline) {
        simulatedOffline.set(offline);
    }

    @Override
    public boolean isSimulatedOffline() {
        return simulatedOffline.get();
    }

    private record RawHttpResponse(int statusCode, Map<String, List<String>> headers, byte[] bytes) {
    }

    @Override
    public HttpResponseData get(String url, Map<String, String> headers)
            throws NetworkUnavailableException, ParseFailedException {
        RawHttpResponse raw = executeGet(url, headers);
        return new HttpResponseData(raw.statusCode(), raw.headers(), new String(raw.bytes(), StandardCharsets.UTF_8));
    }

    @Override
    public byte[] getBytes(String url) throws NetworkUnavailableException, ParseFailedException {
        RawHttpResponse raw = executeGet(url, Map.of());
        if (raw.statusCode() < 200 || raw.statusCode() >= 300) {
            throw new NetworkUnavailableException("HTTP " + raw.statusCode() + " fetching binary resource.");
        }
        return raw.bytes();
    }

    private RawHttpResponse executeGet(String url, Map<String, String> headers)
            throws NetworkUnavailableException, ParseFailedException {
        if (simulatedOffline.get()) {
            throw new NetworkUnavailableException("Simulated offline mode is active.");
        }
        URI initialUri = validateHttpUri(url);

        NetworkUnavailableException lastNetworkError = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            if (attempt > 0) {
                sleepBackoff(attempt);
                if (simulatedOffline.get()) {
                    throw new NetworkUnavailableException("Simulated offline mode is active.");
                }
            }
            try {
                RawHttpResponse response = executeWithRedirects(initialUri, headers);
                if (isRetryableStatus(response.statusCode()) && attempt < MAX_RETRIES) {
                    LOG.fine("Retryable HTTP " + response.statusCode() + " from " + initialUri);
                    continue;
                }
                return response;
            } catch (NetworkUnavailableException ex) {
                lastNetworkError = ex;
                LOG.fine("Network attempt " + (attempt + 1) + " failed for " + initialUri + ": " + ex.getMessage());
            }
        }
        if (lastNetworkError != null) {
            throw lastNetworkError;
        }
        throw new NetworkUnavailableException("Unable to reach " + initialUri.getHost());
    }

    private RawHttpResponse executeWithRedirects(URI startUri, Map<String, String> headers)
            throws NetworkUnavailableException, ParseFailedException {
        URI current = startUri;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(current)
                    .timeout(requestTimeout)
                    .header("User-Agent", USER_AGENT)
                    .GET();
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    reqBuilder.header(entry.getKey(), entry.getValue());
                }
            }

            HttpResponse<InputStream> response;
            try {
                response = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new NetworkUnavailableException("Request was cancelled.", ex);
            } catch (IOException ex) {
                throw new NetworkUnavailableException("Connection failed: " + ex.getMessage(), ex);
            }

            int status = response.statusCode();
            if (isRedirect(status)) {
                closeQuietly(response.body());
                if (hop == MAX_REDIRECTS) {
                    throw new NetworkUnavailableException("Too many redirects (more than " + MAX_REDIRECTS + ").");
                }
                List<String> locations = response.headers().allValues("Location");
                String location = null;
                if (!locations.isEmpty()) {
                    location = locations.get(0);
                }
                if (location == null || location.isBlank()) {
                    throw new ParseFailedException("Redirect response missing Location header.");
                }
                current = resolveRedirect(current, location);
                continue;
            }

            byte[] body = readBoundedBody(response.body());
            return new RawHttpResponse(status, response.headers().map(), body);
        }
        throw new NetworkUnavailableException("Exceeded redirect limit.");
    }

    private byte[] readBoundedBody(InputStream stream) throws NetworkUnavailableException, ParseFailedException {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new ParseFailedException("Response exceeded " + maxBytes + " byte safety cap.");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (ParseFailedException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new NetworkUnavailableException("Failed while reading response: " + ex.getMessage(), ex);
        }
    }

    private URI resolveRedirect(URI base, String location) throws ParseFailedException {
        try {
            URI resolved = base.resolve(location.trim());
            return validateHttpUri(resolved.toString());
        } catch (IllegalArgumentException ex) {
            throw new ParseFailedException("Invalid redirect target: " + location, ex);
        }
    }

    public static URI validateHttpUri(String rawUrl) throws ParseFailedException {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new ParseFailedException("URL must not be blank.");
        }
        try {
            URI uri = new URI(rawUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null) {
                throw new ParseFailedException("Missing URL scheme.");
            }
            String lower = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(lower) && !"https".equals(lower)) {
                throw new ParseFailedException("Only http and https URLs are allowed (got " + scheme + ").");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new ParseFailedException("URL host is missing.");
            }
            return uri;
        } catch (URISyntaxException ex) {
            throw new ParseFailedException("Malformed URL: " + rawUrl, ex);
        }
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static boolean isRetryableStatus(int status) {
        return status == 429 || (status >= 500 && status <= 599);
    }

    private void sleepBackoff(int attempt) throws NetworkUnavailableException {
        long millis = initialBackoff.toMillis() * (1L << (attempt - 1));
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new NetworkUnavailableException("Request interrupted during retry backoff.", ex);
        }
    }

    private static void closeQuietly(InputStream in) {
        if (in == null) {
            return;
        }
        try {
            in.close();
        } catch (IOException ignored) {
            // Best-effort close on redirect body.
        }
    }
}
