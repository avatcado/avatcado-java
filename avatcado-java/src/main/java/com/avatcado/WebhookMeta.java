package com.avatcado;

import java.time.Instant;

/** Signed validation metadata. The request ID identifies the submitted job. Failures omit provenance. */
public record WebhookMeta(String requestId, String source, SourceStatus sourceStatus, Boolean cached,
                          Boolean stale, Instant cachedAt) {
    @Override public String toString() { return "WebhookMeta[redacted]"; }
}
