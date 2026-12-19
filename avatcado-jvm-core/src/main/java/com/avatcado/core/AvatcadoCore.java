package com.avatcado.core;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Shared immutable client for the JVM SDKs. Reuse an instance to share connections across calls. */
public final class AvatcadoCore {
    private static final URI API = URI.create("https://api.avatcado.com");
    private static final ScheduledThreadPoolExecutor TIMER = timer();
    private final URI baseUrl;
    private final String key, userAgent;
    private final Transport transport;
    private final Duration timeout, totalTimeout, maxRetryDelay;
    private final int maxRetries;
    private final Consumer<Attempt> listener;

    private static ScheduledThreadPoolExecutor timer() {
        var pool = new ScheduledThreadPoolExecutor(1, task -> {
            var thread = new Thread(task, "avatcado-timeouts");
            thread.setDaemon(true);
            thread.setContextClassLoader(null);
            return thread;
        });
        pool.setRemoveOnCancelPolicy(true);
        pool.setKeepAliveTime(10, TimeUnit.SECONDS);
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    private AvatcadoCore(Builder builder) {
        key = header(builder.key, false);
        userAgent = header(builder.userAgent, true);
        String url = Objects.requireNonNull(builder.baseUrl).toString();
        if (!url.matches("https://api[.]avatcado[.]com/?")
                && !(url.matches("http://127[.]0[.]0[.]1:[1-9][0-9]{0,4}/?")
                    && builder.baseUrl.getPort() <= 65535))
            throw new IllegalArgumentException("Expected the API origin or an explicit loopback gateway");
        baseUrl = builder.baseUrl;
        timeout = duration(builder.timeout);
        totalTimeout = duration(builder.totalTimeout);
        maxRetryDelay = duration(builder.maxRetryDelay);
        maxRetries = builder.maxRetries;
        if (maxRetries < 0 || maxRetries > 10) throw new IllegalArgumentException("Retries must be between 0 and 10");
        listener = Objects.requireNonNull(builder.listener);
        if (builder.transport != null) {
            transport = builder.transport;
        } else {
            var http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER);
            if (baseUrl.getScheme().equals("http")) {
                // A fixture request stays on loopback. A cleartext HTTP/2 upgrade adds unapproved headers.
                http.version(HttpClient.Version.HTTP_1_1).proxy(HttpClient.Builder.NO_PROXY);
            }
            transport = Transport.httpClient(http.build());
        }
    }

    private static String header(String value, boolean spaces) {
        if (value == null || value.isBlank() || !value.matches(spaces ? "[ -~]{1,512}" : "[!-~]{1,512}"))
            throw new IllegalArgumentException("Missing or invalid HTTP header value");
        return value;
    }

    private static Duration duration(Duration duration) {
        if (duration == null || duration.isNegative() || duration.isZero() || duration.compareTo(Duration.ofDays(1)) > 0)
            throw new IllegalArgumentException("Durations must be positive and at most one day");
        return duration;
    }

    /** Creates a new builder. */
    public static Builder builder() { return new Builder(); }

    /** Configuration for a reusable client. The API key is required. */
    public static final class Builder {
        private URI baseUrl = API;
        private String key, userAgent = "avatcado-jvm-core/0.1.0";
        private Transport transport;
        private Duration timeout = Duration.ofSeconds(10), totalTimeout = Duration.ofSeconds(30);
        private Duration maxRetryDelay = Duration.ofSeconds(5);
        private int maxRetries;
        private Consumer<Attempt> listener = ignored -> {};

        private Builder() {}
        /** Sets the bearer token. */
        public Builder apiKey(String value) { key = value; return this; }
        /** Identifies the calling language SDK. */
        public Builder userAgent(String value) { userAgent = value; return this; }
        /** Sets the canonical API origin or explicit HTTP loopback gateway. */
        public Builder baseUrl(URI value) { baseUrl = value; return this; }
        /** Limits each exchange, including the response body. Default ten seconds. */
        public Builder timeout(Duration value) { timeout = value; return this; }
        /** Limits the complete operation including all attempts and backoff. Default thirty seconds. */
        public Builder totalTimeout(Duration value) { totalTimeout = value; return this; }
        /** Allows up to ten retries for safe failures. Default zero. */
        public Builder maxRetries(int value) { maxRetries = value; return this; }
        /** Stops retrying if Retry-After or backoff would exceed this duration. Default five seconds. */
        public Builder maxRetryDelay(Duration value) { maxRetryDelay = value; return this; }
        /** Supplies the asynchronous HTTP implementation. */
        public Builder transport(Transport value) { transport = Objects.requireNonNull(value); return this; }
        /** Receives one event per completed attempt. Handlers should return promptly. */
        public Builder onAttempt(Consumer<Attempt> value) { listener = value; return this; }
        /** Validates settings and creates an immutable client. */
        public AvatcadoCore build() { return new AvatcadoCore(this); }
    }

    /**
     * Starts one logical API request with wire field names and an optional caller-provided request ID.
     * Cancel the returned future to cancel the active exchange or pending retry.
     */
    public CompletableFuture<WireResponse> executeAsync(Operation operation, Map<String, ?> arguments, String requestId) {
        if (requestId == null) requestId = UUID.randomUUID().toString();
        if (!requestId.matches("[A-Za-z0-9._:-]{1,128}")) throw new IllegalArgumentException("Invalid request ID");
        var call = new Call(operation, operation.target(baseUrl, arguments), requestId);
        call.start(1);
        return call.result;
    }

    static boolean transientStatus(int status) { return status == 502 || status == 503 || status == 504; }

    private final class Call {
        private final Operation operation;
        private final Operation.Target target;
        private final String requestId;
        private final long deadline = System.nanoTime() + totalTimeout.toNanos();
        private final CompletableFuture<WireResponse> result = new CompletableFuture<>();
        private Future<?> pending;

        Call(Operation operation, Operation.Target target, String requestId) {
            this.operation = operation;
            this.target = target;
            this.requestId = requestId;
            result.whenComplete((response, failure) -> {
                if (result.isCancelled()) cancelPending();
            });
        }

        private synchronized void cancelPending() {
            if (pending != null) pending.cancel(true);
        }

        private synchronized void start(int number) {
            if (result.isDone()) return;
            long started = System.nanoTime();
            long nanos = Math.min(timeout.toNanos(), deadline - started);
            if (nanos <= 0) {
                result.completeExceptionally(localFailure("timeout", operation.method().equals("GET")));
                return;
            }
            var headers = new LinkedHashMap<String, String>();
            headers.put("accept", "application/json");
            headers.put("authorization", "Bearer " + key);
            headers.put("user-agent", userAgent);
            headers.put("x-request-id", requestId);
            if (target.body().length > 0) headers.put("content-type", "application/json");
            var request = new WireRequest(operation.method(), target.uri(), headers, target.body(), Duration.ofNanos(nanos));
            CompletableFuture<WireReply> exchange;
            try {
                exchange = Objects.requireNonNull(transport.send(request));
            } catch (RuntimeException e) {
                finish(number, started, null, e);
                return;
            }
            pending = exchange;
            var observed = new CompletableFuture<WireReply>();
            var alarm = TIMER.schedule(() -> CompletableFuture.runAsync(() -> {
                if (observed.completeExceptionally(new TimeoutException())) exchange.cancel(true);
            }), nanos - (System.nanoTime() - started), TimeUnit.NANOSECONDS);
            exchange.whenComplete((response, error) -> {
                if (error == null) observed.complete(response);
                else observed.completeExceptionally(error);
            });
            observed.whenComplete((response, error) -> {
                alarm.cancel(false);
                finish(number, started, response, error);
            });
        }

        private void finish(int number, long started, WireReply reply, Throwable error) {
            if (result.isDone()) return;
            boolean read = operation.method().equals("GET");
            WireResponse success = null;
            CoreException failure = null;
            if (System.nanoTime() - started >= timeout.toNanos() || deadline - System.nanoTime() <= 0) {
                failure = localFailure("timeout", read);
            } else if (error != null || reply == null) {
                if (error instanceof CompletionException) error = error.getCause();
                if (error instanceof CoreException cause && cause.code().equals("invalid_response")) {
                    failure = invalidResponse(cause.status(), cause.rateLimit(), read && cause.retryable());
                } else {
                    boolean expired = error instanceof TimeoutException || error instanceof HttpTimeoutException;
                    failure = localFailure(expired ? "timeout" : "network_error", read);
                }
            } else {
                try { success = decode(reply, read); }
                catch (CoreException e) { failure = e; }
            }
            var delay = retryDelay(number, failure);
            var attempt = new Attempt(operation, number, reply == null ? failure.status() : reply.status(),
                failure == null ? null : failure.code(), requestId, Duration.ofNanos(System.nanoTime() - started),
                delay != null);
            try { listener.accept(attempt); }
            catch (RuntimeException ignored) { /* Observability must not change the result. */ }
            if (failure == null) result.complete(success);
            else if (delay == null) result.completeExceptionally(failure);
            else scheduleRetry(number + 1, delay);
        }

        private CoreException localFailure(String code, boolean read) {
            return new CoreException(code, 0, Map.of(), Map.of("request_id", requestId), RateLimit.EMPTY, read);
        }

        private synchronized void scheduleRetry(int number, Duration delay) {
            if (result.isDone()) return;
            pending = TIMER.schedule(() -> CompletableFuture.runAsync(() -> start(number)),
                delay.toNanos(), TimeUnit.NANOSECONDS);
        }

        private Duration retryDelay(int number, CoreException failure) {
            if (failure == null || !failure.retryable() || number > maxRetries) return null;
            var delay = failure.rateLimit().retryAfter();
            if (delay == null) {
                long base = 100L << (number - 1);
                delay = Duration.ofMillis(ThreadLocalRandom.current().nextLong(base, 2 * base));
            }
            if (delay.compareTo(maxRetryDelay) > 0 || delay.toNanos() >= deadline - System.nanoTime()) return null;
            return delay;
        }

        private CoreException invalidResponse(int status, RateLimit limit, boolean retryable) {
            return new CoreException("invalid_response", status, Map.of(), Map.of("request_id", requestId), limit, retryable);
        }

        private WireResponse decode(WireReply reply, boolean read) {
            int status = reply.status();
            var limit = RateLimit.parse(reply.headers());
            if (reply.exceedsLimit()) throw invalidResponse(status, limit, false);
            Map<String, Object> body;
            try { body = WireJson.readObject(reply.body()); }
            catch (CoreException ignored) { body = Map.of(); }
            var meta = body.get("meta") instanceof Map<?, ?> ? WireJson.object(body.get("meta")) : Map.<String, Object>of();
            boolean hasId = meta.get("request_id") instanceof String id && !id.isBlank();
            if (status >= 200 && status < 300) {
                var response = new WireResponse(status, body.get("data"), meta, limit);
                boolean queued = operation == Operation.ASYNC_VALIDATE_VAT_NUMBER
                    || operation == Operation.ASYNC_BATCH_VALIDATE_VAT_NUMBERS;
                try {
                    if (!hasId || status != (queued ? 202 : 200) || body.containsKey("error"))
                        throw CoreException.invalidResponse();
                    if (operation == Operation.LIST_VAT_RATES) response.listData();
                    else response.objectData();
                    return response;
                } catch (CoreException malformed) {
                    throw new CoreException("invalid_response", status, Map.of(),
                        hasId ? meta : Map.of("request_id", requestId), limit, false);
                }
            }
            var error = body.get("error") instanceof Map<?, ?> ? WireJson.object(body.get("error")) : Map.<String, Object>of();
            String code = error.get("code") instanceof String text && text.matches("(?!(?:avat|vtly|whsec)_)[a-z][a-z0-9_]{0,79}")
                ? text : "invalid_response";
            boolean burst = status == 429 && code.equals("burst_limit_exceeded") && hasId && !body.containsKey("data")
                && error.get("message") instanceof String message && !message.isBlank();
            boolean retryable = (burst || read && transientStatus(status)) && limit.validDelay(reply.headers());
            throw new CoreException(code, status, error,
                hasId ? meta : Map.of("request_id", reply.headers().getOrDefault("x-request-id", requestId)),
                limit, retryable);
        }
    }
}
