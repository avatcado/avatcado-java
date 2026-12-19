package com.avatcado;

import java.time.*;
import java.util.*;

/** Verifies raw callbacks offline using a server-side signing secret and a bounded timestamp window. */
public final class WebhookVerifier {
    private final String secret;
    private final Clock clock;
    private final Duration tolerance;

    /** Uses UTC and a five minute tolerance in either direction. */
    public WebhookVerifier(String secret) {
        this(secret, Clock.systemUTC(), Duration.ofMinutes(5));
    }

    /** Supplies a clock for deterministic tests and a tolerance from zero to five minutes. */
    public WebhookVerifier(String secret, Clock clock, Duration tolerance) {
        if (secret == null || secret.isBlank()) throw new IllegalArgumentException("Webhook signing secret required");
        if (tolerance == null || tolerance.isNegative() || tolerance.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Webhook tolerance must be between zero and five minutes");
        this.secret = secret;
        this.clock = Objects.requireNonNull(clock);
        this.tolerance = tolerance;
    }

    /**
     * Authenticates the exact body bytes before parsing the event. Reject duplicate HTTP headers before flattening.
     * @throws WebhookVerificationException if verification or payload decoding fails
     */
    public WebhookEvent verify(byte[] body, Map<String, String> headers) {
        try {
            var data = com.avatcado.core.WebhookVerifier.verify(body, headers, secret, clock.instant(), tolerance);
            return Decoder.event(data);
        } catch (RuntimeException ignored) {
            throw new WebhookVerificationException();
        }
    }
}
