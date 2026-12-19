package com.avatcado;

/** Batch totals. Succeeded includes completed negative checks. Failed counts checks that could not complete. */
public record BatchSummary(int total, int succeeded, int failed) {
    @Override public String toString() { return "BatchSummary[redacted]"; }
}
