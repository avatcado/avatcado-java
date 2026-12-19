package com.avatcado;

import java.time.Instant;

/** Batch result provenance. Historic webhook deliveries may omit any of these fields. */
public record ItemMeta(String source, SourceStatus sourceStatus, Boolean cached, Boolean stale,
                       Instant cachedAt) {
    @Override public String toString() { return "ItemMeta[redacted]"; }
}
