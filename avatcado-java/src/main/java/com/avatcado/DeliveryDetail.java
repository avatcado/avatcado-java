package com.avatcado;

import com.avatcado.core.WireJson;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Delivery evidence. Treat payload, headers and receiver text as sensitive and untrusted. */
public record DeliveryDetail(UUID id, String eventType, URI url, boolean success,
                             Integer responseStatus, Integer durationMs, int attemptNumber,
                             Instant createdAt, Map<String, Object> requestPayload,
                             Map<String, String> requestHeaders, String responseBody) {
    /** Makes a defensive copy of the supplied collections. */
    public DeliveryDetail {
        requestPayload = WireJson.readObject(WireJson.write(requestPayload));
        requestHeaders = Map.copyOf(requestHeaders);
    }

    @Override public String toString() { return "DeliveryDetail[redacted]"; }
}
