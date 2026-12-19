package com.avatcado;

import static org.junit.jupiter.api.Assertions.*;
import static com.avatcado.GatewayCheck.*;

import com.avatcado.core.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;

class ContractTest {
    private static final String KEY = "avat_test_sdk_fixture";
    private final Map<String, Object> fixture =
        WireJson.readObject(Files.readAllBytes(Path.of("../tests/fixtures/contract-v1.json")));

    ContractTest() throws IOException {}

    @TestFactory List<DynamicTest> clientContract() {
        assertEquals(1, fixture.get("version"));
        var tests = new ArrayList<DynamicTest>();
        var operations = new HashSet<>();
        for (Object value : (List<?>) fixture.get("cases")) {
            var scenario = object(value);
            operations.add(scenario.get("operation"));
            tests.add(DynamicTest.dynamicTest((String) scenario.get("id"), () -> exercise(scenario)));
        }
        assertEquals(53, tests.size());
        assertEquals(Operation.values().length, operations.size());
        return tests;
    }

    private void exercise(Map<String, Object> scenario) throws Exception {
        var request = object(scenario.get("request"));
        var expected = object(scenario.get("response"));
        var body = object(expected.get("body"));
        int status = (int) expected.get("status");
        var calls = new AtomicInteger();
        var requestId = (String) object(request.get("headers")).get("x-request-id");
        var captured = new AtomicReference<WireRequest>();
        var api = AvatcadoClient.builder().apiKey(KEY).transport(actual -> {
            captured.set(actual);
            calls.incrementAndGet();
            return CompletableFuture.completedFuture(new WireReply(status, headers(expected), WireJson.write(body)));
        }).build().withRequestId(requestId);
        if (status >= 400) {
            var failure = assertThrows(AvatcadoException.class, () -> send(api, (String) scenario.get("operation"), request));
            assertEquals(status, failure.status());
            assertEquals(object(body.get("error")).get("code"), failure.code());
            assertEquals(requestId, failure.requestId());
            compare(body.get("error"), failure.error());
            assertFalse(failure.toString().contains(requestId));
            assertFalse(failure.toString().contains(KEY));
            if (status == 429) {
                assertInstanceOf(RateLimitException.class, failure);
                assertEquals(Duration.ofSeconds(Long.parseLong(headers(expected).get("retry-after"))),
                    failure.rateLimit().retryAfter());
                assertEquals(scenario.get("id").equals("burst"), failure.retryable());
            }
            if (status == 503) assertInstanceOf(UnavailableException.class, failure);
            if (status == 422) assertInstanceOf(InvalidRequestException.class, failure);
            if (status == 401) assertInstanceOf(AuthenticationException.class, failure);
            if (status == 403) assertInstanceOf(PermissionException.class, failure);
            if (status == 404) assertInstanceOf(NotFoundException.class, failure);
        } else {
            var response = send(api, (String) scenario.get("operation"), request);
            assertEquals(status, response.status());
            compare(body.get("data"), response.data());
            compare(body.get("meta"), response.meta());
            assertFalse(response.toString().contains(requestId));
        }
        assertEquals(1, calls.get());
        var actual = captured.get();
        assertEquals("https://api.avatcado.com" + request.get("path"), actual.uri().toString());
        assertEquals(request.get("method"), actual.method());
        assertEquals("Bearer " + KEY, actual.headers().get("authorization"));
        assertEquals("application/json", actual.headers().get("accept"));
        assertTrue(actual.headers().get("user-agent").startsWith("avatcado-java/"));
        headers(request).forEach((name, value) -> assertEquals(value, actual.headers().get(name)));
        if (request.containsKey("body")) assertEquals(request.get("body"), WireJson.readObject(actual.body()));
        else {
            assertEquals(0, actual.body().length);
            assertFalse(actual.headers().containsKey("content-type"));
        }
        for (Object item : (List<?>) scenario.getOrDefault("callbacks", List.of())) {
            var callback = object(item);
            var headers = headers(callback);
            var bytes = callback.get("body").toString().getBytes(StandardCharsets.UTF_8);
            var now = Instant.ofEpochSecond(Long.parseLong(headers.get("x-avatcado-timestamp")));
            var verifier = new WebhookVerifier((String) fixture.get("webhook_secret"),
                Clock.fixed(now, ZoneOffset.UTC), Duration.ofMinutes(5));
            var event = verifier.verify(bytes, headers);
            compare(WireJson.readObject(bytes), event);
            assertEquals(!event.event().equals("test"), event.eventKey().isPresent());
            bytes[0] = 0;
            assertThrows(WebhookVerificationException.class, () -> verifier.verify(bytes, headers));
        }
    }

    @Test void refusesMissingOrNonGatewayTargets() {
        assertThrows(IllegalArgumentException.class, () -> GatewayCheck.origin(null));
        for (String invalid : List.of("https://api.avatcado.com", "http://localhost:8800", "http://127.0.0.1",
                "http://127.0.0.1:0", "http://127.0.0.1:8800/", "http://127.0.0.1:8800?test", "http://127.0.0.1:65536"))
            assertThrows(IllegalArgumentException.class, () -> GatewayCheck.origin(invalid));
        assertEquals(8800, GatewayCheck.origin("http://127.0.0.1:8800").getPort());
    }
}
