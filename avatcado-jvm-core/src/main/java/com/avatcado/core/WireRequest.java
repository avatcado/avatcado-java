package com.avatcado.core;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/** One authenticated attempt. Treat the URI, headers and body as sensitive. */
public record WireRequest(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) {
    /** Copies headers and bytes. An empty array indicates the absence of an HTTP body. */
    public WireRequest {
        Objects.requireNonNull(method);
        Objects.requireNonNull(uri);
        Objects.requireNonNull(timeout);
        headers = WireJson.headers(headers);
        body = Objects.requireNonNull(body).clone();
    }

    /** Returns an independent copy. */
    @Override public byte[] body() { return body.clone(); }
    @Override public String toString() { return "WireRequest[redacted]"; }
}
