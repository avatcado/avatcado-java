package com.avatcado;

import java.util.UUID;

/** Accepted asynchronous validation. Use the job request ID to match a signed callback. */
public record Submission(UUID requestId, SubmissionStatus status, String vatNumber) {
    @Override public String toString() { return "Submission[redacted]"; }
}
