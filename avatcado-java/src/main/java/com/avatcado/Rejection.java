package com.avatcado;

/** One async submission rejected before queueing. */
public record Rejection(String vatNumber, ValidationError error) {
    @Override public String toString() { return "Rejection[redacted]"; }
}
