package com.avatcado.core;

import java.util.Map;
import java.util.Objects;

/** Response bytes from a single transport attempt. Headers ignore case. */
public record WireReply(int status, Map<String, String> headers, byte[] body) {
    /** Copies response headers and bytes. */
    public WireReply {
        if (status < 100 || status > 599) throw new IllegalArgumentException("Invalid HTTP status");
        headers = WireJson.headers(headers);
        body = Objects.requireNonNull(body).clone();
    }

    boolean exceedsLimit() { return body.length > WireJson.MAX_PAYLOAD_BYTES; }

    /** Returns an independent copy. */
    @Override public byte[] body() { return body.clone(); }
    @Override public String toString() { return "WireReply[status=" + status + "]"; }
}
