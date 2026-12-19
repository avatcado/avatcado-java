package com.avatcado;

import static org.junit.jupiter.api.Assertions.*;

import com.avatcado.core.Operation;
import com.avatcado.core.WireJson;
import com.avatcado.core.WireReply;
import com.avatcado.testing.AvatcadoMock;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;

class ClientTest {
    private static AvatcadoClient.Builder builder() { return AvatcadoClient.builder().apiKey("avat_test_sdk_fixture"); }

    @Test void observersComposeWhileKeepingThePrimaryCallbackAndBuiltClientsIndependent() {
        var mock = new AvatcadoMock().vat("DE111111111").valid().vat("DE111111111").valid();
        var events = new ArrayList<String>();
        var builder = builder().transport(mock)
            .onAttempt(a -> events.add("replaced"))
            .addAttemptListener(a -> { throw new IllegalStateException("Backend unavailable"); })
            .addAttemptListener(a -> events.add("metrics"))
            .onAttempt(a -> events.add("primary"));
        var first = builder.build();
        var second = builder.addAttemptListener(a -> events.add("extra")).build();
        assertTrue(first.vat().validate("DE111111111").data().valid());
        assertEquals(List.of("primary", "metrics"), events);
        assertTrue(second.vat().validate("DE111111111").data().valid());
        assertEquals(List.of("primary", "metrics", "primary", "metrics", "extra"), events);
        mock.verify();
    }

    @Test void distinguishesNegativeOutageAndMalformedWithoutCredentials() {
        var mock = new AvatcadoMock();
        mock.vat("DE111111111").valid().vat("DE000000000").invalid()
            .vat("DE999999999").unavailable().vat("DE123").malformed().eori("GB111111111111").valid();
        var client = mock.client();
        var response = client.vat().validate("DE111111111");
        assertTrue(response.data().valid());
        assertEquals("test", response.meta().mode());
        assertFalse(client.vat().validateAsync("DE000000000").join().data().valid());
        assertThrows(UnavailableException.class, () -> client.vat().validate("DE999999999"));
        assertThrows(InvalidRequestException.class, () -> client.vat().validate("DE123"));
        assertTrue(client.eori().validate("GB111111111111").data().valid());
        assertEquals(5, mock.callCount());
        mock.verify();
        assertThrows(AssertionError.class, () -> client.vat().validate("DE111111111"));
    }

    @Test void acceptsUnknownOptionalPropertiesAndPreservesDecimalRates() {
        var mock = new AvatcadoMock();
        var data = Map.of("country_code", "AT", "country_name", "Austria", "currency", "EUR",
            "standard_rate", 20, "other_rates", List.of(Map.of("rate", 4.9, "type", "super_reduced")),
            "updated_at", "2026-01-15T12:00:00Z", "new_field", true);
        mock.respond(Operation.GET_VAT_RATE_BY_COUNTRY, 200,
            Map.of("data", data, "meta", Map.of("request_id", "synthetic", "extra", 3)));
        var answer = mock.client().rates().getAsync("at").join().data();
        assertEquals("4.9", answer.otherRates().get(0).rate().toPlainString());
        assertThrows(UnsupportedOperationException.class, answer.otherRates()::clear);
        mock.verify();
    }

    @Test void malformedWireIsNeverAValidOrInvalidNumber() {
        for (String bad : List.of("null", "\"false\"", "0", "[]", "{}")) {
            var json = """
                {"data":{"valid":%s,"company":null,"vat_number":"private","country_code":"DE",
                "requested_at":"2026-01-15T12:00:00Z"},"meta":{"request_id":"private",
                "source":"test","source_status":"live","cached":false,"stale":false}}
                """.formatted(bad);
            var api = builder().transport(r -> CompletableFuture.completedFuture(new WireReply(200, Map.of(),
                json.getBytes(StandardCharsets.UTF_8)))).build();
            var ex = assertThrows(InvalidResponseException.class, () -> api.vat().validate("DE111111111"));
            assertEquals(200, ex.status());
            assertEquals("invalid_response", ex.code());
            assertEquals("private", ex.requestId());
            assertFalse(ex.toString().contains("private"));
        }
    }

    @Test void redactsErrorsAndRetainsRequestContext() {
        var seen = new AtomicReference<String>();
        var api = builder().onAttempt(event -> seen.set(event.toString()))
            .transport(r -> CompletableFuture.completedFuture(new WireReply(422, Map.of(), WireJson.write(
                Map.of("error", Map.of("code", "invalid_vat_format", "message", "private",
                        "details", List.of(Map.of("field", "vat_number", "message", "private"))),
                    "meta", Map.of("request_id", "private", "validation_id", "private")))))).build();
        var failure = assertThrows(InvalidRequestException.class,
            () -> api.withRequestId("private").vat().validate("private"));
        assertEquals("private", failure.requestId());
        assertEquals("private", failure.validationId());
        assertEquals(1, failure.error().details().size());
        assertNull(failure.getCause());
        for (var item : List.of(seen.get(), failure.toString(), failure.error().toString(), failure.error().details().toString(),
                VatOptions.builder().requesterVatNumber("private").build().toString(),
                new WebhookConfig(URI.create("https://private.example.test"), "private", true, Instant.EPOCH).toString()))
            assertFalse(item.contains("private"));
    }

    @Test void callerCancellationAndInterruptionPropagate() throws Exception {
        var pending = new CompletableFuture<WireReply>();
        var api = builder().transport(r -> pending).build();
        assertTrue(api.vat().validateAsync("DE111111111").cancel(true));
        assertTrue(pending.isCancelled());

        var started = new CountDownLatch(1);
        var other = new CompletableFuture<WireReply>();
        var result = new CompletableFuture<Boolean>();
        var blocking = builder().transport(r -> { started.countDown(); return other; }).build();
        var thread = new Thread(() -> {
            try { blocking.vat().validate("DE111111111"); }
            catch (RequestInterruptedException expected) { result.complete(Thread.currentThread().isInterrupted()); }
        });
        thread.start();
        assertTrue(started.await(2, TimeUnit.SECONDS));
        thread.interrupt();
        assertTrue(result.get(2, TimeUnit.SECONDS));
        assertTrue(other.isCancelled());
    }

    @Test void neverRetriesAmbiguousWrites() {
        var count = new AtomicInteger();
        var api = builder().maxRetries(2).transport(r -> {
            count.incrementAndGet();
            return CompletableFuture.failedFuture(new IllegalStateException("private"));
        }).build();
        List<Runnable> writes = List.of(
            () -> api.vat().submit("DE111111111"),
            () -> api.vat().submitBatch(List.of("DE111111111")),
            () -> api.vat().validateBatch(List.of("DE111111111")),
            () -> api.webhooks().setConfig(URI.create("https://example.test/receiver")),
            () -> api.webhooks().deleteConfig(),
            () -> api.webhooks().test(),
            () -> api.webhooks().replayDelivery(UUID.randomUUID()));
        for (Runnable send : writes) {
            var ex = assertThrows(ConnectionException.class, send::run);
            assertFalse(ex.retryable());
            assertFalse(ex.toString().contains("private"));
        }
        assertEquals(writes.size(), count.get());
    }

    @Test void rejectsInvalidSettingsBeforeAnyCall() {
        assertThrows(IllegalArgumentException.class, () -> AvatcadoClient.builder().build());
        assertThrows(IllegalArgumentException.class, () -> builder().apiKey("unsafe\n").build());
        assertThrows(IllegalArgumentException.class, () -> builder().maxRetries(-1).build());
        assertThrows(IllegalArgumentException.class, () -> builder().totalTimeout(Duration.ZERO).build());
        assertThrows(IllegalArgumentException.class, () -> builder().httpClient(
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()));
        assertThrows(IllegalArgumentException.class, () -> new WebhookVerifier("test", Clock.systemUTC(), Duration.ofSeconds(301)));
    }

    @Test void falseReceiverStatusIsSuccessfulApiCall() {
        var mock = new AvatcadoMock().respond(Operation.TEST_WEBHOOK, 200, Map.of(
            "data", Map.of("success", false, "status_code", 500, "duration_ms", 5),
            "meta", Map.of("request_id", "synthetic")));
        var outcome = mock.client().webhooks().test().data();
        assertFalse(outcome.success());
        assertEquals(500, outcome.statusCode());
        mock.verify();
    }
}
