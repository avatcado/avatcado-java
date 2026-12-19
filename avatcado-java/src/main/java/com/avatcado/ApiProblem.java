package com.avatcado;

import java.net.URI;
import java.time.Instant;
import java.util.List;

/** Structured failure fields. Only the code is guaranteed. Never log identifying fields or untrusted messages. */
public record ApiProblem(String code, String message, URI docsUrl, String vatNumber,
                         String requesterVatNumber, String eoriNumber, String plan, Integer limit,
                         Instant resetsAt, URI upgradeUrl, List<FieldError> details) {
    /** Makes a defensive copy of the supplied collections. */
    public ApiProblem {
        details = List.copyOf(details);
    }

    @Override public String toString() { return "ApiProblem[redacted]"; }
}
