package example;

import com.avatcado.WebhookVerificationException;
import com.avatcado.WebhookVerifier;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Receiver logic after rejecting duplicate headers and reading the unmodified request bytes. */
public final class Receiver {
    private final WebhookVerifier verifier;
    private final Set<String> processed = ConcurrentHashMap.newKeySet();

    public Receiver(WebhookVerifier verifier) { this.verifier = verifier; }

    public int receive(byte[] raw, Map<String, String> headers) {
        try {
            var event = verifier.verify(raw, headers);
            // In production, atomically insert the signed job key and enqueue work in one durable transaction.
            event.eventKey().ifPresent(key -> {
                if (processed.add(key)) System.out.println("Accepted " + event.event());
            });
            return 204;
        } catch (WebhookVerificationException rejected) {
            return 400;
        }
    }

    static void verifyExample() {
        var clock = Clock.fixed(Instant.ofEpochSecond(1768478400), ZoneOffset.UTC);
        var receiver = new Receiver(new WebhookVerifier("synthetic-webhook-key-v1", clock, Duration.ofMinutes(5)));
        var headers = Map.of("X-Avatcado-Signature", "sha256=55607bb7dcdd20555b798d932a323a59a54bd4381904d9d0d5f30b71300c33d0",
            "X-Avatcado-Timestamp", "1768478400");
        var raw = """
            {"event":"validation.completed","data":{"valid":true,"vat_number":"DE111111111","country_code":"DE",\
            "company":{"name":"STUB COMPANY","address":"STUB ADDRESS"},"requested_at":"2026-01-15T12:00:00.000Z"},\
            "meta":{"request_id":"00000000-0000-4000-8000-000000000004","source":"vies","source_status":"live",\
            "cached":false,"stale":false},"created_at":"2026-01-15T12:00:00.000Z"}\
            """.getBytes(StandardCharsets.UTF_8);
        if (receiver.receive(raw, headers) != 204 || receiver.receive(raw, headers) != 204 || receiver.processed.size() != 1)
            throw new AssertionError("Signed callback deduplication failed");
        raw[0] = 0;
        if (receiver.receive(raw, headers) != 400) throw new AssertionError("Tampered body accepted");
    }
}
