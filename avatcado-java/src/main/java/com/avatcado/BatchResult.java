package com.avatcado;

import java.util.List;

/** Ordered per-item outcomes. Duplicate input numbers retain their original positions. */
public record BatchResult(List<BatchItem> results, BatchSummary summary) {
    /** Makes a defensive copy of the supplied collections. */
    public BatchResult {
        results = List.copyOf(results);
    }

    @Override public String toString() { return "BatchResult[redacted]"; }
}
