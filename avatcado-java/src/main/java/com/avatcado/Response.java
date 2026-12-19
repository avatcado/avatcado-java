package com.avatcado;

import com.avatcado.core.RateLimit;

/** A successful HTTP exchange including typed data, metadata and rate headers. */
public record Response<D, M extends RequestMeta>(D data, M meta, RateLimit rateLimit, int status) {
    /** Correlation ID for support and tracing. */
    public String requestId() { return meta.requestId(); }

    @Override public String toString() { return "Response[status=" + status + "]"; }
}
