package com.avatcado;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * VAT and GST options. Null flags inherit server defaults.
 * A requester normally disables both cache and fallback unless explicitly enabled.
 */
public record VatOptions(String requesterVatNumber, Boolean cache, Boolean fallback) {
    /** Uses the service defaults for all settings. */
    public static VatOptions defaults() { return new VatOptions(null, null, null); }
    /** Creates options with only the supplied fields included. */
    public static Builder builder() { return new Builder(); }
    @Override public String toString() { return "VatOptions[redacted]"; }

    Map<String, Object> arguments(String field, Object value) {
        var result = new LinkedHashMap<String, Object>();
        result.put(field, value);
        if (requesterVatNumber != null) result.put("requester_vat_number", requesterVatNumber);
        if (cache != null) result.put("cache", cache);
        if (fallback != null) result.put("fallback", fallback);
        return result;
    }

    /** Builder for optional VAT fields. */
    public static final class Builder {
        private String requester;
        private Boolean cache, fallback;

        private Builder() {}
        /** Requests a consultation number where supported. */
        public Builder requesterVatNumber(String value) { requester = value; return this; }
        /** Explicitly allows or disables using a stored answer. */
        public Builder cache(boolean value) { cache = value; return this; }
        /** Explicitly allows or disables a national register fallback. */
        public Builder fallback(boolean value) { fallback = value; return this; }
        /** Returns an immutable options object. */
        public VatOptions build() { return new VatOptions(requester, cache, fallback); }
    }
}
