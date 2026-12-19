package com.avatcado;

/** A failed item or callback. Rejections carry the VAT number on the enclosing entry. Messages may contain customer data. */
public record ValidationError(String code, String message, String vatNumber) {
    @Override public String toString() { return "ValidationError[redacted]"; }
}
