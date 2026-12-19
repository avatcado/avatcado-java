package com.avatcado;

import java.time.Instant;

/** A completed VAT or GST check. Company and consultation number can be null even for a valid result. */
public record VatResult(boolean valid, String vatNumber, String countryCode, Company company,
                        Instant requestedAt, String consultationNumber) {
    @Override public String toString() { return "VatResult[redacted]"; }
}
