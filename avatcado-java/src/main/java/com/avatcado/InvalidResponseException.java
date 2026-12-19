package com.avatcado;

import com.avatcado.core.CoreException;
import com.avatcado.core.WireResponse;
import java.util.Map;

/** Unexpected status, malformed JSON or incompatible response fields. */
public final class InvalidResponseException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    InvalidResponseException(CoreException source) { super(source); }

    InvalidResponseException(WireResponse response) {
        super(response.status(), Decoder.problem("invalid_response", Map.of()),
            (String) response.meta().get("request_id"), null, response.rateLimit(), false);
    }
}
