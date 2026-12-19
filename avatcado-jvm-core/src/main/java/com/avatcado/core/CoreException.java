package com.avatcado.core;

import java.util.Map;

/** Transport or API failure. Exposes sensitive details only through explicit accessors. */
public final class CoreException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String code;
    private final int status;
    private final transient Map<String, Object> error;
    private final transient Map<String, Object> meta;
    private final transient RateLimit rateLimit;
    private final boolean retryable;

    CoreException(String code, int status, Map<String, Object> error, Map<String, Object> meta,
                  RateLimit rateLimit, boolean retryable) {
        super(status > 0 ? "Avatcado request failed (HTTP " + status + ")" : "Avatcado client failure");
        this.code = code;
        this.status = status;
        this.error = error;
        this.meta = meta;
        this.rateLimit = rateLimit;
        this.retryable = retryable;
    }

    static CoreException local(String code, boolean retryable) {
        return new CoreException(code, 0, Map.of(), Map.of(), RateLimit.EMPTY, retryable);
    }

    static CoreException invalidResponse() { return local("invalid_response", false); }

    /** API code or local failure category. */
    public String code() { return code; }
    /** HTTP status or zero when no HTTP response was received. */
    public int status() { return status; }
    /** Original error fields. May contain customer data. */
    public Map<String, Object> error() { return error; }
    /** Original error metadata. May contain request and validation IDs. */
    public Map<String, Object> meta() { return meta; }
    /** Rate headers available for this failure. */
    public RateLimit rateLimit() { return rateLimit; }
    /** Whether repeating this operation after this failure is safe and potentially useful. */
    public boolean retryable() { return retryable; }
}
