package com.avatcado;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/** One delivery attempt. Receiver status and elapsed time can be absent. */
public record Delivery(UUID id, String eventType, URI url, boolean success, Integer responseStatus,
                       Integer durationMs, int attemptNumber, Instant createdAt) {
    @Override public String toString() { return "Delivery[redacted]"; }
}
