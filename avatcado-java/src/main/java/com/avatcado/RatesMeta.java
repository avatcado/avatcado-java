package com.avatcado;

/** Rate query metadata. Only a list response supplies a count. */
public record RatesMeta(String requestId, Integer count) implements RequestMeta {
    @Override public String toString() { return "RatesMeta[redacted]"; }
}
