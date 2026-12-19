package com.avatcado;

/** Batch request metadata. Each successful item carries its own registry provenance. */
public record BatchMeta(String requestId, Integer requestDurationMs, String mode) implements RequestMeta {
    @Override public String toString() { return "BatchMeta[redacted]"; }
}
