package com.avatcado;

import java.time.Instant;

/** VAT provenance. Only test responses have mode test. Duration and cache timestamp can be absent. */
public record VatMeta(String requestId, Integer requestDurationMs, String mode, String source,
                      SourceStatus sourceStatus, boolean cached, boolean stale, Instant cachedAt) implements RequestMeta {
    @Override public String toString() { return "VatMeta[redacted]"; }
}
