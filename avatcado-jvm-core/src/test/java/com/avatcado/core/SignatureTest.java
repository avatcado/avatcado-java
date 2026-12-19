package com.avatcado.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.*;

class SignatureTest {
    private final Map<String, Object> fixture = WireJson.readObject(
        Files.readAllBytes(Path.of("../tests/fixtures/contract-v1.json")));

    SignatureTest() throws IOException {}

    @Test void refusesOversizeEvenWhenTheSignatureMatches() throws Exception {
        var now = Instant.ofEpochSecond(1_800_000_000L);
        var timestamp = Long.toString(now.getEpochSecond());
        var secret = (String) fixture.get("webhook_secret");
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        int limit = 2 * 1024 * 1024;
        for (int length : new int[]{limit, limit + 1}) {
            byte[] body = new byte[length];
            byte[] prefix = "{\"event\":\"test\"}".getBytes(StandardCharsets.UTF_8);
            System.arraycopy(prefix, 0, body, 0, prefix.length);
            Arrays.fill(body, prefix.length, length, (byte) ' ');
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            var headers = Map.of("x-avatcado-timestamp", timestamp,
                "x-avatcado-signature", "sha256=" + HexFormat.of().formatHex(mac.doFinal(body)));
            if (length == limit) {
                assertEquals("test", WebhookVerifier.verify(body, headers, secret, now, Duration.ZERO).get("event"));
            } else {
                var failure = assertThrows(CoreException.class,
                    () -> WebhookVerifier.verify(body, headers, secret, now, Duration.ZERO));
                assertEquals("invalid_webhook", failure.code());
            }
        }
    }

    @TestFactory List<DynamicTest> signedCallbacks() {
        var tests = new ArrayList<DynamicTest>();
        for (Object value : (List<?>) fixture.get("cases")) {
            var scenario = WireJson.object(value);
            for (Object callback : (List<?>) scenario.getOrDefault("callbacks", List.of())) {
                tests.add(DynamicTest.dynamicTest((String) scenario.get("id"), () -> verify(WireJson.object(callback))));
            }
        }
        assertEquals(5, tests.size());
        return tests;
    }

    private void verify(Map<String, Object> callback) {
        byte[] body = ((String) callback.get("body")).getBytes(StandardCharsets.UTF_8);
        var headers = new HashMap<String, String>();
        WireJson.object(callback.get("headers")).forEach((k, v) -> headers.put(k, (String) v));
        var now = Instant.ofEpochSecond(Long.parseLong(headers.get("x-avatcado-timestamp")));
        var secret = (String) fixture.get("webhook_secret");
        var tolerance = Duration.ofSeconds(300);

        assertEquals(WireJson.readObject(body), WebhookVerifier.verify(body, headers, secret, now, tolerance));
        var partial = new HashMap<>(headers);
        partial.remove("x-vatly-signature");
        partial.remove("x-avatcado-timestamp");
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, partial, secret, now, tolerance));
        var legacy = new HashMap<>(headers);
        legacy.keySet().removeIf(k -> k.startsWith("x-avatcado"));
        assertEquals(WireJson.readObject(body), WebhookVerifier.verify(body, legacy, secret, now, Duration.ZERO));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, headers, secret, now, tolerance.plusSeconds(1)));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, headers, "incorrect", now, tolerance));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, headers, secret, now.plusSeconds(301), tolerance));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, headers, secret, now.minusSeconds(301), tolerance));
        var tampered = Arrays.copyOf(body, body.length + 1);
        tampered[body.length] = ' ';
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(tampered, headers, secret, now, tolerance));
        var duplicate = new HashMap<>(headers);
        duplicate.put("X-Avatcado-Timestamp", headers.get("x-avatcado-timestamp"));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, duplicate, secret, now, tolerance));
        headers.put("x-vatly-signature", "sha256=" + "0".repeat(64));
        assertThrows(CoreException.class, () -> WebhookVerifier.verify(body, headers, secret, now, tolerance));
    }
}
