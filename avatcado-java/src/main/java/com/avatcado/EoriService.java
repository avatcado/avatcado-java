package com.avatcado;

import com.avatcado.core.Operation;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** European Union and United Kingdom customs registration checks. */
public final class EoriService {
    private final AvatcadoClient client;

    EoriService(AvatcadoClient client) { this.client = client; }

    /** Validates an EORI number with optional cache control. Uses server defaults. */
    public Response<EoriResult, EoriMeta> validate(String number) {
        return AvatcadoClient.await(validateAsync(number));
    }

    /** Validates an EORI number with optional cache control. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<EoriResult, EoriMeta>> validateAsync(String number) {
        return validateAsync(number, new EoriOptions(null));
    }

    /** Validates an EORI number with optional cache control. */
    public Response<EoriResult, EoriMeta> validate(String number, EoriOptions options) {
        return AvatcadoClient.await(validateAsync(number, options));
    }

    /** Validates an EORI number with optional cache control. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<EoriResult, EoriMeta>> validateAsync(String number, EoriOptions options) {
        return client.call(Operation.VALIDATE_EORI_NUMBER, options.cache() == null ? Map.of("eori_number", number)
            : Map.of("eori_number", number, "cache", options.cache()), Decoder::eori);
    }
}
