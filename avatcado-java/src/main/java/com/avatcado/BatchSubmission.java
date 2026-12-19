package com.avatcado;

import java.util.List;
import java.util.UUID;

/** Async batch acknowledgment. A completely rejected batch has a null batch ID and no later callback. */
public record BatchSubmission(UUID batchId, SubmissionStatus status, int total, int accepted,
                              List<Rejection> rejected) {
    /** Makes a defensive copy of the supplied collections. */
    public BatchSubmission {
        rejected = List.copyOf(rejected);
    }

    @Override public String toString() { return "BatchSubmission[redacted]"; }
}
