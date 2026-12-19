package com.avatcado.core;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Verifies timestamped HMAC-SHA256 webhook signatures locally before decoding any JSON. */
public final class WebhookVerifier {
    private WebhookVerifier() {}

    /**
     * Checks the exact raw bytes against the signed timestamp and the supplied clock.
     * Rejects bodies over 2 MiB, conflicting legacy headers, duplicate headers and timestamps outside the window.
     * Deduplicate business operations with the signed job identifier from the resulting event.
     * @throws CoreException if any authentication or payload check fails
     */
    public static Map<String, Object> verify(byte[] body, Map<String, String> headers, String secret,
                                              Instant now, Duration tolerance) {
        try {
            if (secret.isBlank() || tolerance.isNegative() || tolerance.compareTo(Duration.ofMinutes(5)) > 0) throw invalid();
            if (body.length > WireJson.MAX_PAYLOAD_BYTES) throw invalid();
            byte[] raw = body.clone();
            var normalized = WireJson.headers(headers);
            for (String prefix : List.of("x-avatcado-", "x-vatly-")) {
                if (normalized.containsKey(prefix + "timestamp") != normalized.containsKey(prefix + "signature"))
                    throw invalid();
            }
            String timestamp = header(normalized, "timestamp");
            String signature = header(normalized, "signature");
            if (timestamp == null || !timestamp.matches("[1-9][0-9]{0,11}")
                    || signature == null || !signature.matches("sha256=[a-f0-9]{64}")) throw invalid();
            var issued = Instant.ofEpochSecond(Long.parseLong(timestamp));
            if (Duration.between(issued, Instant.ofEpochSecond(now.getEpochSecond())).abs().compareTo(tolerance) > 0)
                throw invalid();
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            byte[] received = HexFormat.of().parseHex(signature.substring(7));
            if (!MessageDigest.isEqual(mac.doFinal(raw), received)) throw invalid();
            var payload = WireJson.readObject(raw);
            String eventHeader = header(normalized, "event");
            header(normalized, "delivery-id");
            if (!(payload.get("event") instanceof String event) || event.isBlank()
                    || (eventHeader != null && !event.equals(eventHeader))) throw invalid();
            return payload;
        } catch (GeneralSecurityException | RuntimeException ignored) {
            throw invalid();
        }
    }

    private static String header(Map<String, String> headers, String key) {
        String current = headers.get("x-avatcado-" + key);
        String legacy = headers.get("x-vatly-" + key);
        if (current != null && legacy != null && !current.equals(legacy)) throw invalid();
        return current != null ? current : legacy;
    }

    private static CoreException invalid() { return CoreException.local("invalid_webhook", false); }
}
