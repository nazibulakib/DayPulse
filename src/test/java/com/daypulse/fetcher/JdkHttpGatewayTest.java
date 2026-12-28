package com.daypulse.fetcher;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;

class JdkHttpGatewayTest {

    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void retriesTransientServerErrorsAndSendsUserAgent() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        AtomicReference<String> seenAgent = new AtomicReference<>();

        server.createContext("/flaky", exchange -> {
            seenAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            int attempt = calls.incrementAndGet();
            int status = attempt < 3 ? 503 : 200;
            byte[] body = (attempt < 3 ? "busy" : "{\"ok\":true}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        JdkHttpGateway gateway = new JdkHttpGateway(Duration.ofSeconds(3), Duration.ofMillis(20), 1024 * 1024);
        HttpResponseData response = gateway.get(baseUrl + "/flaky");

        assertEquals(200, response.statusCode());
        assertEquals("{\"ok\":true}", response.body());
        assertEquals(3, calls.get());
        assertEquals(HttpGateway.USER_AGENT, seenAgent.get());
    }

    @Test
    void followsUpToFiveRedirectsAndRejectsExcessiveHops() throws Exception {
        server.createContext("/hop", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            int n = Integer.parseInt(query.substring("n=".length()));
            if (n > 0) {
                exchange.getResponseHeaders().add("Location", "/hop?n=" + (n - 1));
                exchange.sendResponseHeaders(302, -1);
            } else {
                byte[] body = "arrived".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            }
            exchange.close();
        });

        JdkHttpGateway gateway = new JdkHttpGateway(Duration.ofSeconds(3), Duration.ofMillis(10), 64 * 1024);
        assertEquals("arrived", gateway.get(baseUrl + "/hop?n=3").body());
        assertThrows(NetworkUnavailableException.class, () -> gateway.get(baseUrl + "/hop?n=6"));
    }

    @Test
    void enforcesByteCapHttpSchemeOnlyAndOfflineToggle() throws Exception {
        server.createContext("/big", exchange -> {
            byte[] big = "x".repeat(2048).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, big.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(big);
            }
        });

        JdkHttpGateway gateway = new JdkHttpGateway(Duration.ofSeconds(3), Duration.ofMillis(10), 1024);
        assertThrows(ParseFailedException.class, () -> gateway.get(baseUrl + "/big"));
        assertThrows(ParseFailedException.class, () -> gateway.get("file:///etc/hosts"));
        assertThrows(ParseFailedException.class, () -> gateway.get("ftp://example.com/data"));

        gateway.setSimulatedOffline(true);
        assertThrows(NetworkUnavailableException.class, () -> gateway.get(baseUrl + "/big"));
    }
}
