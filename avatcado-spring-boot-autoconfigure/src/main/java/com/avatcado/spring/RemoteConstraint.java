package com.avatcado.spring;

import jakarta.validation.ValidationException;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;

final class RemoteConstraint {
    private RemoteConstraint() {}

    static boolean check(ObjectProvider<RegistryChecks> checks, Function<RegistryChecks, RegistryChecks.Status> call) {
        RegistryChecks service = checks.getIfAvailable();
        if (service == null) throw new ValidationException("Explicitly set avatcado.remote-validation-enabled=true");
        return switch (call.apply(service)) {
            case REGISTERED -> true;
            case UNREGISTERED, MALFORMED -> false;
            case UNAVAILABLE -> throw new ValidationException("Registry temporarily unavailable");
            case SIMULATED_REGISTERED, SIMULATED_UNREGISTERED ->
                throw new ValidationException("Simulated answer cannot establish registration");
            case REVIEW_REQUIRED -> throw new ValidationException("Registry answer requires review");
        };
    }
}
