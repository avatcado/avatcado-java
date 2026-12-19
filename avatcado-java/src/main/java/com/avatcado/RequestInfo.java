package com.avatcado;

/** Metadata for submissions and webhook management. This is the HTTP request ID. */
public record RequestInfo(String requestId) implements RequestMeta {
    @Override public String toString() { return "RequestInfo[redacted]"; }
}
