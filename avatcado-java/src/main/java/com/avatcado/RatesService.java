package com.avatcado;

import com.avatcado.core.Operation;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Published rates including standard and reduced tax percentages. */
public final class RatesService {
    private final AvatcadoClient client;

    RatesService(AvatcadoClient client) { this.client = client; }

    /** Lists rates for every supported country. */
    public Response<List<VatRate>, RatesMeta> list() {
        return AvatcadoClient.await(listAsync());
    }

    /** Lists rates for every supported country. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<List<VatRate>, RatesMeta>> listAsync() {
        return client.call(Operation.LIST_VAT_RATES, Map.of(), Decoder::rates);
    }

    /** Looks up rates by two-letter country code. */
    public Response<VatRate, RatesMeta> get(String countryCode) {
        return AvatcadoClient.await(getAsync(countryCode));
    }

    /** Looks up rates by two-letter country code. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<VatRate, RatesMeta>> getAsync(String countryCode) {
        return client.call(Operation.GET_VAT_RATE_BY_COUNTRY, Map.of("country_code", countryCode), Decoder::rate);
    }
}
