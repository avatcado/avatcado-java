package com.avatcado;

import java.time.Instant;

/** EORI provenance. The source identifies EC EOS, HMRC or the test service. */
public record EoriMeta(String requestId, Integer requestDurationMs, String mode, String source,
                       SourceStatus sourceStatus, boolean cached, boolean stale, Instant cachedAt) implements RequestMeta {
    @Override public String toString() { return "EoriMeta[redacted]"; }
}
