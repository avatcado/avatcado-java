package com.avatcado.spring;

import com.avatcado.AvatcadoClient;

/** Customize the shared client after property binding. Multiple beans run in Spring order. */
@FunctionalInterface
public interface AvatcadoClientCustomizer {
    /** Configures transport, tracing or another application-specific policy. */
    void customize(AvatcadoClient.Builder builder);
}
