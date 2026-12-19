package com.avatcado;

/** Set cache to false for a fresh EORI check or null for server defaults. */
public record EoriOptions(Boolean cache) {
    @Override public String toString() { return "EoriOptions[redacted]"; }
}
