package com.avatcado;

/** Whether the webhook configuration was removed. */
public record Deletion(boolean deleted) {
    @Override public String toString() { return "Deletion[redacted]"; }
}
