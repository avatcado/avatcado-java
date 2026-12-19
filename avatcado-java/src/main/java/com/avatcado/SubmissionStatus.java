package com.avatcado;

/** State at submission time. */
public enum SubmissionStatus {
    /** Wait for a signed callback. */
    PENDING,
    /** No entries could be queued. */
    COMPLETED
}
