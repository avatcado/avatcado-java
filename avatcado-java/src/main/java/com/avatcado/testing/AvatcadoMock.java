package com.avatcado.testing;

import com.avatcado.AvatcadoClient;
import com.avatcado.core.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Deterministic FIFO transport for application tests. Unmatched operations fail immediately.
 * It never opens a socket and never needs credentials. Create a fresh mock for each test.
 */
public final class AvatcadoMock implements Transport {
    private final Queue<Function<WireRequest, WireReply>> expected = new ArrayDeque<>();
    private int calls;

    /** Starts with no configured responses. */
    public AvatcadoMock() {}

    /** Returns a normal client bound to this transport and a public synthetic credential. */
    public AvatcadoClient client() {
        return AvatcadoClient.builder().apiKey("avat_test_sdk_fixture").transport(this).build();
    }

    /** Configures one exact VAT lookup. */
    public Validation vat(String number) { return new Validation(number, false); }
    /** Configures one exact EORI lookup. */
    public Validation eori(String number) { return new Validation(number, true); }

    /** Queues a custom API envelope for any supported operation. */
    public synchronized AvatcadoMock respond(Operation operation, int status, Map<String, ?> envelope) {
        var reply = new WireReply(status, Map.of("content-type", "application/json"), WireJson.write(envelope));
        expected.add(request -> {
            String path = operation.path().replace("{id}", "[^/]+").replace("{country_code}", "[A-Z]{2}");
            if (!operation.method().equals(request.method()) || !request.uri().getRawPath().matches(path))
                throw new AssertionError("Unexpected operation, expected " + operation);
            return reply;
        });
        return this;
    }

    /** Number of attempted HTTP exchanges. */
    public synchronized int callCount() { return calls; }

    /** Fails if any expected calls remain unused. */
    public synchronized void verify() {
        if (!expected.isEmpty()) throw new AssertionError("Unused Avatcado responses " + expected.size());
    }

    /** Clears expectations and recorded counts between tests. */
    public synchronized void reset() { expected.clear(); calls = 0; }

    /** Handles one recorded request. */
    @Override public synchronized CompletableFuture<WireReply> send(WireRequest request) {
        calls++;
        if (expected.isEmpty()) throw new AssertionError("Unexpected Avatcado request");
        return CompletableFuture.completedFuture(expected.remove().apply(request));
    }

    /** A single expected check. Choose one answer to enqueue it. */
    public final class Validation {
        private final String number;
        private final boolean customs;

        private Validation(String number, boolean customs) {
            if (number == null || number.length() < 2) throw new IllegalArgumentException("Number must include a country prefix");
            this.number = number;
            this.customs = customs;
        }

        /** Simulates a positive registry answer without public company details. */
        public AvatcadoMock valid() { return enqueue(200, true); }
        /** Simulates a completed check with a negative answer. */
        public AvatcadoMock invalid() { return enqueue(200, false); }
        /** Simulates a temporary upstream outage. */
        public AvatcadoMock unavailable() { return enqueue(503, false); }
        /** Simulates a number with invalid syntax. */
        public AvatcadoMock malformed() { return enqueue(422, false); }

        private AvatcadoMock enqueue(int status, boolean valid) {
            String field = customs ? "eori_number" : "vat_number";
            var operation = customs ? Operation.VALIDATE_EORI_NUMBER : Operation.VALIDATE_VAT_NUMBER;
            synchronized (AvatcadoMock.this) {
                expected.add(request -> {
                    String query = request.uri().getRawQuery();
                    if (!request.method().equals("GET") || !request.uri().getRawPath().equals(operation.path())
                            || query == null || !first(query, field).equals(number))
                        throw new AssertionError("Unexpected Avatcado lookup");
                    String id = request.headers().get("x-request-id");
                    if (status != 200) {
                        String code = status == 503 ? "upstream_unavailable"
                            : customs ? "invalid_eori_format" : "invalid_vat_format";
                        return reply(status, Map.of("error", Map.of("code", code, "message", "Fixture response", field, number),
                            "meta", Map.of("request_id", id)));
                    }
                    var data = new LinkedHashMap<String, Object>();
                    data.put("valid", valid);
                    data.put(field, number);
                    data.put("country_code", number.substring(0, 2).toUpperCase(Locale.ROOT));
                    data.put("company", null);
                    data.put("requested_at", "2026-01-15T12:00:00Z");
                    var meta = Map.of("request_id", id, "mode", "test", "source", "test",
                        "source_status", "live", "cached", false, "stale", false);
                    return reply(status, Map.of("data", data, "meta", meta));
                });
            }
            return AvatcadoMock.this;
        }

        private static String first(String query, String field) {
            return Arrays.stream(query.split("&"))
                .filter(pair -> pair.startsWith(field + "="))
                .map(pair -> URLDecoder.decode(pair.substring(field.length() + 1), StandardCharsets.UTF_8))
                .findFirst().orElse("");
        }

        private static WireReply reply(int status, Map<String, ?> body) {
            return new WireReply(status, Map.of("content-type", "application/json"), WireJson.write(body));
        }
    }
}
