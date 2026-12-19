package com.avatcado;

/** Identifies an HTTP call, distinct from any job ID returned in the response data. */
public interface RequestMeta {
    /** Request ID reported by the API. */
    String requestId();
}
