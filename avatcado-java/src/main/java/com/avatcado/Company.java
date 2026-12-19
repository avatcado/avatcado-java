package com.avatcado;

/** Company details from the registry. The address can be null. */
public record Company(String name, String address) {
    @Override public String toString() { return "Company[redacted]"; }
}
