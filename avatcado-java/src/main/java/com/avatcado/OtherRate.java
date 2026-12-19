package com.avatcado;

import java.math.BigDecimal;

/** An additional rate as a percentage, with the classification returned by the API. */
public record OtherRate(BigDecimal rate, String type) {
    @Override public String toString() { return "OtherRate[redacted]"; }
}
