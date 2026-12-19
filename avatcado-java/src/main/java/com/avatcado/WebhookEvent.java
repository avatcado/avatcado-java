package com.avatcado;

import java.time.Instant;
import java.util.*;

/** Authenticated webhook payload. Delivery headers are outside the signed bytes. */
public sealed interface WebhookEvent {
    /** Signed event name. */
    String event();
    /** Signed event creation time. Replayed events retain this original time. */
    Instant createdAt();
    /** Signed job key for atomic deduplication, empty for a test delivery. */
    Optional<String> eventKey();

    /** A receiver test with no validation job. */
    record Test(TestMessage data, Instant createdAt) implements WebhookEvent {
        @Override public String event() { return "test"; }
        @Override public Optional<String> eventKey() { return Optional.empty(); }
        @Override public String toString() { return "WebhookEvent.Test[redacted]"; }
    }

    /** Message from a test callback. */
    record TestMessage(String message) {
        @Override public String toString() { return "TestMessage[redacted]"; }
    }

    /** A completed job. Check the valid field for the answer. */
    record Completed(VatResult data, WebhookMeta meta, Instant createdAt) implements WebhookEvent {
        @Override public String event() { return "validation.completed"; }
        @Override public Optional<String> eventKey() { return Optional.of("validation:" + meta.requestId()); }
        @Override public String toString() { return "WebhookEvent.Completed[redacted]"; }
    }

    /** A job that could not be completed. */
    record Failed(FailedValidation data, WebhookMeta meta, ValidationError error, Instant createdAt)
            implements WebhookEvent {
        @Override public String event() { return "validation.failed"; }
        @Override public Optional<String> eventKey() { return Optional.of("validation:" + meta.requestId()); }
        @Override public String toString() { return "WebhookEvent.Failed[redacted]"; }
    }

    /** Submitted number and optional requester for a failed job. */
    record FailedValidation(String vatNumber, String requesterVatNumber) {
        @Override public String toString() { return "FailedValidation[redacted]"; }
    }

    /** All accepted entries have completed or failed. Inline rejections are excluded. */
    record BatchCompleted(BatchCompletion data, Instant createdAt) implements WebhookEvent {
        @Override public String event() { return "batch.completed"; }
        @Override public Optional<String> eventKey() { return Optional.of("batch:" + data.batchId()); }
        @Override public String toString() { return "WebhookEvent.BatchCompleted[redacted]"; }
    }

    /** Final results of a previously accepted batch. */
    record BatchCompletion(UUID batchId, List<BatchItem> results, BatchSummary summary) {
        /** Copies the list of outcomes. */
        public BatchCompletion { results = List.copyOf(results); }
        @Override public String toString() { return "BatchCompletion[redacted]"; }
    }
}
