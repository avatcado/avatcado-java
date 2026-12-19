package com.avatcado.core;

import java.util.List;
import java.util.Map;

/** API envelope after successful transport and JSON validation. Sensitive fields are accessible directly. */
public final class WireResponse {
    private final int status;
    private final Object data;
    private final Map<String, Object> meta;
    private final RateLimit rateLimit;

    WireResponse(int status, Object data, Map<String, Object> meta, RateLimit rateLimit) {
        this.status = status;
        this.data = data;
        this.meta = meta;
        this.rateLimit = rateLimit;
    }

    /** HTTP status. */
    public int status() { return status; }
    /** JSON object or array of rate objects. */
    public Object data() { return data; }
    /** Single response object. */
    public Map<String, Object> objectData() { return WireJson.object(data); }
    /** All rates, for the list rates endpoint. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listData() {
        if (!(data instanceof List<?> list) || !list.stream().allMatch(Map.class::isInstance))
            throw CoreException.invalidResponse();
        return (List<Map<String, Object>>) data;
    }
    /** Response metadata, including the HTTP request identifier. */
    public Map<String, Object> meta() { return meta; }
    /** Available rate headers. */
    public RateLimit rateLimit() { return rateLimit; }
    @Override public String toString() { return "WireResponse[status=" + status + "]"; }
}
