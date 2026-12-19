package com.avatcado;

import com.avatcado.core.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.function.*;

/**
 * Thread-safe Java client for Avatcado. Reuse one instance, inject it into application services and
 * use {@link #withRequestId(String)} to scope an identifier to one logical operation.
 */
public final class AvatcadoClient {
    private final AvatcadoCore core;
    private final String requestId;
    private final boolean liveKeyPrefix;
    private final VatService vat = new VatService(this);
    private final EoriService eori = new EoriService(this);
    private final RatesService rates = new RatesService(this);
    private final WebhooksService webhooks = new WebhooksService(this);

    private AvatcadoClient(AvatcadoCore core, String requestId, boolean liveKeyPrefix) {
        this.core = core;
        this.requestId = requestId;
        this.liveKeyPrefix = liveKeyPrefix;
    }

    /** Creates a client builder. */
    public static Builder builder() { return new Builder(); }
    /** Returns an independent request scope sharing the same connection pool. */
    public AvatcadoClient withRequestId(String value) {
        return new AvatcadoClient(core, Objects.requireNonNull(value), liveKeyPrefix);
    }
    /** Reports the configured key prefix only. Verify each response's mode and provenance separately. */
    public boolean hasLiveKeyPrefix() { return liveKeyPrefix; }
    /** VAT and GST validation and queue submissions. */
    public VatService vat() { return vat; }
    /** EORI validation. */
    public EoriService eori() { return eori; }
    /** Tax rates. */
    public RatesService rates() { return rates; }
    /** Webhook configuration, tests and recorded deliveries. */
    public WebhooksService webhooks() { return webhooks; }

    /** Configuration for a reusable client. */
    public static final class Builder {
        private final AvatcadoCore.Builder core = AvatcadoCore.builder().userAgent("avatcado-java/0.1.0");
        private boolean liveKeyPrefix;
        private Consumer<Attempt> primary = ignored -> {};
        private final ArrayList<Consumer<Attempt>> listeners = new ArrayList<>();

        private Builder() {}
        /** Required server-side bearer key. Use a test key for synthetic responses. */
        public Builder apiKey(String value) {
            core.apiKey(value);
            liveKeyPrefix = value != null && value.matches("(?:avat|vtly)_live_.+");
            return this;
        }
        /** Uses the canonical API origin or an explicit loopback test gateway. */
        public Builder baseUrl(URI value) { core.baseUrl(value); return this; }
        /** Limits each attempt including response body consumption. Default ten seconds. */
        public Builder timeout(Duration value) { core.timeout(value); return this; }
        /** Limits all attempts plus backoff. Default thirty seconds. */
        public Builder totalTimeout(Duration value) { core.totalTimeout(value); return this; }
        /** Opts into retries for safe failures. Default zero. */
        public Builder maxRetries(int value) { core.maxRetries(value); return this; }
        /** Do not retry if the required wait exceeds this duration. Default five seconds. */
        public Builder maxRetryDelay(Duration value) { core.maxRetryDelay(value); return this; }
        /** Supplies a shared JDK client with redirects disabled. The caller retains ownership. */
        public Builder httpClient(HttpClient client) { return transport(Transport.httpClient(client)); }
        /** Supplies a custom asynchronous HTTP implementation or offline fake. */
        public Builder transport(Transport value) { core.transport(value); return this; }
        /** Sets the primary observer. Avoid logging request IDs or using them as metric tags. */
        public Builder onAttempt(Consumer<Attempt> value) { primary = value; return this; }
        /** Adds an independent observer after the primary callback. Keep all observers brief. */
        public Builder addAttemptListener(Consumer<Attempt> value) {
            listeners.add(Objects.requireNonNull(value));
            return this;
        }
        /** Builds the client after validating all configuration. */
        public AvatcadoClient build() {
            core.onAttempt(observer());
            return new AvatcadoClient(core.build(), null, liveKeyPrefix);
        }

        private Consumer<Attempt> observer() {
            if (listeners.isEmpty()) return primary;
            var snapshot = new ArrayList<>(listeners);
            snapshot.add(0, Objects.requireNonNull(primary));
            return attempt -> {
                for (var callback : snapshot) {
                    try { callback.accept(attempt); }
                    catch (RuntimeException ignored) { /* Run the other observers even when one fails. */ }
                }
            };
        }
    }

    <T> CompletableFuture<T> call(Operation operation, Map<String, ?> arguments, Function<WireResponse, T> decode) {
        var pending = core.executeAsync(operation, arguments, requestId);
        var result = new CompletableFuture<T>();
        result.whenComplete((unused, failure) -> {
            if (result.isCancelled()) pending.cancel(true);
        });
        pending.whenComplete((reply, failure) -> {
            if (failure instanceof CoreException cause) result.completeExceptionally(AvatcadoException.from(cause));
            else if (failure instanceof CancellationException) result.cancel(true);
            else if (failure != null) result.completeExceptionally(new AvatcadoException("network_error"));
            else {
                try { result.complete(decode.apply(reply)); }
                catch (RuntimeException invalid) { result.completeExceptionally(new InvalidResponseException(reply)); }
            }
        });
        return result;
    }

    static <T> T await(CompletableFuture<T> call) {
        try {
            return call.get();
        } catch (InterruptedException interrupted) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw new RequestInterruptedException();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof AvatcadoException exception) throw exception;
            throw new AvatcadoException("network_error");
        }
    }
}
