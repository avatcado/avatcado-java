package com.avatcado;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** VAT or GST rates in percentage points for one country. */
public record VatRate(String countryCode, String countryName, String currency, BigDecimal standardRate,
                      List<OtherRate> otherRates, Instant updatedAt) {
    /** Makes a defensive copy of the supplied collections. */
    public VatRate {
        otherRates = List.copyOf(otherRates);
    }

    @Override public String toString() { return "VatRate[redacted]"; }
}
