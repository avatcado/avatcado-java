package com.avatcado;

import java.time.Instant;

/** A completed EORI check. The registry may withhold company details. */
public record EoriResult(boolean valid, String eoriNumber, String countryCode, Company company,
                         Instant requestedAt) {
    @Override public String toString() { return "EoriResult[redacted]"; }
}
