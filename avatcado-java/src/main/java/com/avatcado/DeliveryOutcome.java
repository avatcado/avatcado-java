package com.avatcado;

/** Receiver outcome for a test or replay. HTTP success from Avatcado can accompany a failed delivery. */
public record DeliveryOutcome(boolean success, Integer statusCode, Integer durationMs) {
    @Override public String toString() { return "DeliveryOutcome[redacted]"; }
}
