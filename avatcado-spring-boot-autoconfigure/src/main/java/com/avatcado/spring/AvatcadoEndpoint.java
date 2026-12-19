package com.avatcado.spring;

import java.util.Map;
import org.springframework.boot.actuate.endpoint.annotation.*;

/** Optional read-only Actuator summary. It never makes a network probe or exposes credentials. */
@Endpoint(id = "avatcado")
public final class AvatcadoEndpoint {
    private final AvatcadoProperties settings;

    /** Binds a read-only configuration snapshot. */
    public AvatcadoEndpoint(AvatcadoProperties settings) { this.settings = settings; }

    /** Reports configured budgets and validation policy without account-specific data. */
    @ReadOperation
    public Map<String, Object> configuration() {
        return Map.of("timeout", settings.timeout().toString(),
            "totalTimeout", settings.totalTimeout().toString(),
            "maxRetries", settings.maxRetries(),
            "remoteValidation", settings.remoteValidationEnabled());
    }
}
