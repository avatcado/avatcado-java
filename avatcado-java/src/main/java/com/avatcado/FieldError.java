package com.avatcado;

/** A field that failed API validation. Messages may contain user input. */
public record FieldError(String field, String message) {
    @Override public String toString() { return "FieldError[redacted]"; }
}
