package com.avatcado.core;

import static com.avatcado.core.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApiTest {
    private static AvatcadoCore.Builder builder() {
        return AvatcadoCore.builder().apiKey("sensitive").maxRetries(2).maxRetryDelay(Duration.ofSeconds(1));
    }

    private static WireReply reply(int status, String body) {
        return new WireReply(status, Map.of("Retry-After", "0"), body.getBytes(StandardCharsets.UTF_8));
    }

    private static final WireReply SUCCESS = reply(200, """
        {"data":{"success":false},"meta":{"request_id":"private"}}
        """);

    @Test void sharesOneRequestIdEscapesInputsAndTracesWithoutSecrets() {
        var requests = new CopyOnWriteArrayList<WireRequest>();
        var attempts = new CopyOnWriteArrayList<Attempt>();
        var api = builder().transport(r -> {
            requests.add(r);
            return CompletableFuture.completedFuture(requests.size() == 1 ? reply(503, "{}") : SUCCESS);
        }).onAttempt(attempts::add).build();
        var result = api.executeAsync(VALIDATE_VAT_NUMBER, Map.of("vat_number", "A +&/", "cache", false), "private").join();
        assertEquals(2, requests.size());
        for (var r : requests) {
            assertEquals("https://api.avatcado.com/v1/validate?vat_number=A%20%2B%26%2F&cache=false", r.uri().toString());
            assertEquals("private", r.headers().get("x-request-id"));
            assertEquals("Bearer sensitive", r.headers().get("Authorization"));
            assertEquals(0, r.body().length);
            assertFalse(r.toString().contains("sensitive"));
            assertFalse(r.toString().contains("private"));
        }
        assertEquals(List.of(true, false), attempts.stream().map(Attempt::willRetry).toList());
        assertFalse(attempts.toString().contains("private"));
        assertFalse(result.toString().contains("private"));
        assertEquals(false, result.objectData().get("success"));
    }

    @Test void dangerousRetriesRequireStructuredPreDispatchRefusal() {
        var burst = reply(429, """
            {"error":{"code":"burst_limit_exceeded","message":"limit"},"meta":{"request_id":"private"}}
            """);
        for (var refusal : List.of(reply(503, "{}"), reply(307, "{}"), reply(429, """
            {"error":{"code":"burst_limit_exceeded"}}
            """), reply(429, """
            {"error":{"code":"rate_limit_exceeded","message":"quota"},"meta":{"request_id":"i"}}
            """), burst)) {
            var n = new AtomicInteger();
            var api = builder().transport(r -> CompletableFuture.completedFuture(n.incrementAndGet() == 1 ? refusal : SUCCESS)).build();
            var result = api.executeAsync(TEST_WEBHOOK, Map.of(), null);
            if (refusal == burst) {
                assertEquals(200, result.join().status());
                assertEquals(2, n.get());
            } else {
                assertThrows(CompletionException.class, result::join);
                assertEquals(1, n.get());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"soon", "", "-1", "60,0", "Fri, 02 Jan 1970 00:00:00 GMT,0"})
    void neverShortenAnAmbiguousServerRetryDelay(String delay) {
        var headers = Map.of("Retry-After", delay);
        var body = WireJson.write(Map.of("error", Map.of("code", "burst_limit_exceeded", "message", "Fixture"),
            "meta", Map.of("request_id", "fixture")));
        for (var operation : List.of(TEST_WEBHOOK, LIST_VAT_RATES)) {
            int status = operation == TEST_WEBHOOK ? 429 : 503;
            var n = new AtomicInteger();
            var api = builder().transport(r -> {
                n.incrementAndGet();
                return CompletableFuture.completedFuture(new WireReply(status, headers, body));
            }).build();
            var call = api.executeAsync(operation, Map.of(), null);
            var failure = assertInstanceOf(CoreException.class, assertThrows(CompletionException.class, call::join).getCause());
            assertEquals(status, failure.status());
            assertFalse(failure.retryable());
            assertEquals(1, n.get());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://api.avatcado.com.evil.test", "https://api.avatcado.com@other.test",
        "http://127.0.0.1:8000/path", "http://localhost:9000", "http://127.0.0.1", "http://127.0.0.1:8000?url",
        "http://api.avatcado.com", "https://example.test", "http://127.0.0.1:0", "http://127.0.0.1:65536"})
    void rejectsUntrustedOrigins(String origin) {
        assertThrows(IllegalArgumentException.class, () -> builder().baseUrl(URI.create(origin)).build());
    }

    @Test void badPathAndHeadersAreNeverDispatched() {
        var api = builder().transport(r -> { throw new AssertionError(); }).build();
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(GET_WEBHOOK_DELIVERY, Map.of("id", "../a"), null));
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(GET_VAT_RATE_BY_COUNTRY, Map.of("country_code", ".."), null));
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(TEST_WEBHOOK, Map.of(), "private\n"));
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(LIST_WEBHOOK_DELIVERIES, Map.of("limit", 51), null));
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(LIST_WEBHOOK_DELIVERIES, Map.of("other", false), null));
        assertThrows(IllegalArgumentException.class, () -> api.executeAsync(PUT_WEBHOOK_CONFIG, Map.of("url", "http://example.test"), null));
    }

    @Test void callerCancellationAndBudgetCancelPendingTransport() throws Exception {
        for (boolean cancel : List.of(false, true)) {
            var pending = new CompletableFuture<WireReply>();
            var api = builder().totalTimeout(Duration.ofMillis(cancel ? 500 : 50)).transport(r -> pending).build();
            var call = api.executeAsync(LIST_VAT_RATES, Map.of(), null);
            if (cancel) assertTrue(call.cancel(true));
            else {
                var cause = assertThrows(ExecutionException.class, () -> call.get(2, TimeUnit.SECONDS)).getCause();
                assertEquals("timeout", assertInstanceOf(CoreException.class, cause).code());
            }
            assertThrows(CancellationException.class, () -> pending.get(1, TimeUnit.SECONDS));
        }
    }

    @Test void cancelDuringBackoffPreventsNextAttempt() throws Exception {
        var n = new AtomicInteger();
        var api = builder().transport(r -> {
            n.incrementAndGet();
            return CompletableFuture.completedFuture(new WireReply(503, Map.of(), new byte[0]));
        }).build();
        var call = api.executeAsync(LIST_VAT_RATES, Map.of(), null);
        assertTrue(call.cancel(true));
        Thread.sleep(350);
        assertEquals(1, n.get());
    }

    @Test void abortsIfRetryAfterExceedsBudgetAndHidesTransportDetails() {
        var n = new AtomicInteger();
        var api = builder().transport(r -> {
            n.incrementAndGet();
            return CompletableFuture.completedFuture(new WireReply(503, Map.of("Retry-After", "4"), new byte[0]));
        }).build();
        var call = api.executeAsync(LIST_VAT_RATES, Map.of(), null);
        assertThrows(CompletionException.class, call::join);
        assertEquals(1, n.get());
        var failed = builder().transport(r -> { throw new IllegalStateException("private"); }).build()
            .executeAsync(TEST_WEBHOOK, Map.of(), null);
        var cause = assertInstanceOf(CoreException.class, assertThrows(CompletionException.class, failed::join).getCause());
        assertEquals("network_error", cause.code());
        assertNull(cause.getCause());
        assertFalse(cause.toString().contains("private"));
        assertFalse(cause.retryable());
    }

    @Test void malformedSuccessAndNetworkFailureRetainSafeRequestContext() {
        var api = builder().transport(r -> CompletableFuture.completedFuture(
            reply(200, "{\"data\":null,\"meta\":{\"request_id\":\"remote\"}}"))).build();
        var call = api.executeAsync(VALIDATE_VAT_NUMBER, Map.of("vat_number", "DE123"), "local");
        var failure = assertInstanceOf(CoreException.class, assertThrows(CompletionException.class, call::join).getCause());
        assertEquals(200, failure.status());
        assertEquals("invalid_response", failure.code());
        assertEquals("remote", failure.meta().get("request_id"));

        var offline = builder().transport(r -> CompletableFuture.failedFuture(new IllegalStateException())).build();
        var unavailable = offline.executeAsync(TEST_WEBHOOK, Map.of(), "local");
        var error = assertInstanceOf(CoreException.class,
            assertThrows(CompletionException.class, unavailable::join).getCause());
        assertEquals("local", error.meta().get("request_id"));
    }

    @Test void aTransportThatMissesTheDeadlineCannotReturnALateSuccess() {
        var api = builder().totalTimeout(Duration.ofMillis(20)).transport(r -> {
            try { Thread.sleep(60); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            return CompletableFuture.completedFuture(SUCCESS);
        }).build();
        var call = api.executeAsync(TEST_WEBHOOK, Map.of(), null);
        var error = assertInstanceOf(CoreException.class, assertThrows(CompletionException.class, call::join).getCause());
        assertEquals("timeout", error.code());
        assertFalse(error.retryable());
    }

    @Test void requestTimeoutRetriesSafeReadsOnlyAndReusesTheCorrelationId() {
        var first = new CompletableFuture<WireReply>();
        var seen = new CopyOnWriteArrayList<String>();
        var api = builder().timeout(Duration.ofMillis(50)).transport(request -> {
            seen.add(request.headers().get("x-request-id"));
            if (seen.size() == 1) return first;
            return CompletableFuture.completedFuture(SUCCESS);
        }).build();
        var answer = api.executeAsync(GET_WEBHOOK_CONFIG, Map.of(), null).join();
        assertEquals(200, answer.status());
        assertTrue(first.isCancelled());
        assertEquals(2, seen.size());
        assertEquals(seen.get(0), seen.get(1));
    }
}
