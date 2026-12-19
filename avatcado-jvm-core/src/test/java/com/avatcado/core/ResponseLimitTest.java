package com.avatcado.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResponseLimitTest {
    // The JDK can report an I/O failure to the exchange before calling the
    // subscriber. Exercise that ordering without depending on socket timing.
    private static final class InterruptedClient extends java.net.http.HttpClient {
        private final int status;
        InterruptedClient(int status) { this.status = status; }
        public Redirect followRedirects() { return Redirect.NEVER; }
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        public Optional<java.time.Duration> connectTimeout() { return Optional.empty(); }
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        public javax.net.ssl.SSLContext sslContext() { throw new UnsupportedOperationException(); }
        public javax.net.ssl.SSLParameters sslParameters() { throw new UnsupportedOperationException(); }
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        public Version version() { return Version.HTTP_1_1; }
        public Optional<Executor> executor() { return Optional.empty(); }
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
            throw new UnsupportedOperationException();
        }
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                HttpResponse.BodyHandler<T> handler, HttpResponse.PushPromiseHandler<T> push) {
            throw new UnsupportedOperationException();
        }
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                HttpResponse.BodyHandler<T> handler) {
            if (status > 0) handler.apply(new HttpResponse.ResponseInfo() {
                public int statusCode() { return status; }
                public Version version() { return Version.HTTP_1_1; }
                public HttpHeaders headers() {
                    return HttpHeaders.of(Map.of("Retry-After", List.of("90")), (name, value) -> true);
                }
            });
            return CompletableFuture.failedFuture(new java.io.IOException("interrupted"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 401, 429, 503, 504})
    void exchangeFailureBeforeSubscriberNotificationKeepsReceivedHeaders(int status) {
        var client = Transport.httpClient(new InterruptedClient(status));
        var request = new WireRequest("GET", URI.create("https://example.invalid/"), Map.of(), new byte[0],
            java.time.Duration.ofSeconds(1));
        var error = assertThrows(CompletionException.class, () -> client.send(request).join()).getCause();
        if (status == 0) {
            assertInstanceOf(java.io.IOException.class, error);
            return;
        }
        var failure = assertInstanceOf(CoreException.class, error);
        assertEquals(status, failure.status());
        assertEquals("invalid_response", failure.code());
        assertEquals(java.time.Duration.ofSeconds(90), failure.rateLimit().retryAfter());
        assertEquals(status >= 500, failure.retryable());
    }

    private static final int LIMIT = 2 * 1024 * 1024;

    private static byte[] envelope(int length) {
        byte[] output = new byte[length];
        byte[] prefix = "{\"data\":{},\"meta\":{\"request_id\":\"server\"}}".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(prefix, 0, output, 0, prefix.length);
        Arrays.fill(output, prefix.length, length, (byte) ' ');
        return output;
    }

    private static CompletableFuture<WireResponse> request(AvatcadoCore.Builder builder) {
        return builder.apiKey("avat_test_sdk_fixture").maxRetries(1).build()
            .executeAsync(Operation.VALIDATE_VAT_NUMBER, Map.of("vat_number", "DE111111111"), "local");
    }

    private static void rejects(AvatcadoCore.Builder builder, int status) {
        var attempts = new CopyOnWriteArrayList<Attempt>();
        var future = request(builder.onAttempt(attempts::add));
        var error = assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS)).getCause();
        var failure = assertInstanceOf(CoreException.class, error);
        assertEquals("invalid_response", failure.code());
        assertFalse(failure.retryable());
        assertEquals(status, failure.status());
        assertEquals("local", failure.meta().get("request_id"));
        assertEquals(7, failure.rateLimit().remaining());
        assertEquals(1, attempts.size());
        assertEquals(status, attempts.get(0).status());
        assertFalse(attempts.get(0).willRetry());
    }

    @Test void customAdaptersCannotBypassTheDecoderLimit() {
        var headers = Map.of("x-ratelimit-remaining", "7");
        var builder = AvatcadoCore.builder().transport(request ->
            CompletableFuture.completedFuture(new WireReply(200, headers, envelope(LIMIT + 1))));
        rejects(builder, 200);
        builder.transport(request -> CompletableFuture.completedFuture(new WireReply(200, headers, envelope(LIMIT))));
        assertEquals("server", request(builder).join().meta().get("request_id"));
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 401, 403, 429, 503})
    void interruptedRepliesKeepTheirStatusAndDoNotBypassTheRetryDelay(int status) throws Exception {
        var count = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/validate", exchange -> {
            count.incrementAndGet();
            try (exchange) {
                exchange.getResponseHeaders().set("x-ratelimit-remaining", "7");
                if (status == 503) exchange.getResponseHeaders().set("Retry-After", "90");
                exchange.sendResponseHeaders(status, 100);
                exchange.getResponseBody().write(new byte[]{'{', '}'});
                // Force the JDK server to send the headers and body prefix before closing early.
                exchange.getResponseBody().flush();
            }
        });
        server.start();
        try {
            var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var future = request(AvatcadoCore.builder().baseUrl(url));
            var error = assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS)).getCause();
            var failure = assertInstanceOf(CoreException.class, error);
            assertEquals(status, failure.status());
            assertEquals(7, failure.rateLimit().remaining());
            assertEquals("local", failure.meta().get("request_id"));
            if (status == 503) assertEquals(java.time.Duration.ofSeconds(90), failure.rateLimit().retryAfter());
            else assertFalse(failure.retryable());
            assertEquals(1, count.get());
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {502, 503, 504})
    void interruptedTransientReadsCanStillRetry(int status) throws Exception {
        var count = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/validate", exchange -> {
            try (exchange) {
                if (count.incrementAndGet() == 1) {
                    exchange.getResponseHeaders().set("Retry-After", "0");
                    exchange.sendResponseHeaders(status, 100);
                    exchange.getResponseBody().write(new byte[]{'{', '}'});
                    exchange.getResponseBody().flush();
                } else {
                    var body = envelope(100);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
        });
        server.start();
        try {
            var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var attempts = new CopyOnWriteArrayList<Attempt>();
            var future = request(AvatcadoCore.builder().baseUrl(url).onAttempt(attempts::add));
            assertEquals(200, future.get(5, TimeUnit.SECONDS).status());
            assertEquals(List.of(status, 200), attempts.stream().map(Attempt::status).toList());
            assertTrue(attempts.get(0).willRetry());
            assertEquals(2, count.get());
        } finally {
            server.stop(0);
        }
    }

    @Test void repeatedRetryAfterHeadersCannotAuthorizeAnotherWrite() throws Exception {
        var count = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/webhooks/test", exchange -> {
            count.incrementAndGet();
            try (exchange) {
                exchange.getResponseHeaders().add("Retry-After", "90");
                exchange.getResponseHeaders().add("Retry-After", "120");
                var body = WireJson.write(Map.of("error", Map.of("code", "burst_limit_exceeded", "message", "Fixture"),
                    "meta", Map.of("request_id", "fixture")));
                exchange.sendResponseHeaders(429, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var future = AvatcadoCore.builder().apiKey("avat_test_sdk_fixture").baseUrl(url).maxRetries(1)
                .build().executeAsync(Operation.TEST_WEBHOOK, Map.of(), null);
            var error = assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS)).getCause();
            var failure = assertInstanceOf(CoreException.class, error);
            assertEquals(429, failure.status());
            assertEquals("burst_limit_exceeded", failure.code());
            assertFalse(failure.retryable());
            assertEquals(1, count.get());
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 503})
    void stopsReadingExcessChunksBeforeEndOfStream(int status) throws Exception {
        var count = new AtomicInteger();
        var release = new CountDownLatch(1);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/validate", exchange -> {
            count.incrementAndGet();
            try (exchange) {
                exchange.getResponseHeaders().set("x-ratelimit-remaining", "7");
                exchange.sendResponseHeaders(status, 0);
                exchange.getResponseBody().write(envelope(LIMIT + 1));
                exchange.getResponseBody().flush();
                // A reader must stop at the bound even if more chunks could follow.
                try { release.await(8, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
        });
        server.start();
        try {
            var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            rejects(AvatcadoCore.builder().baseUrl(url), status);
            assertEquals(1, count.get());
        } finally {
            release.countDown();
            server.stop(0);
        }
    }
}
