package com.avatcado.core;

import java.net.http.*;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An asynchronous HTTP adapter. Each call must send at most once without following redirects.
 * Implementations receive credentials and must propagate cancellation to their underlying exchange.
 */
@FunctionalInterface
public interface Transport {
    /** Starts one request and returns promptly. */
    CompletableFuture<WireReply> send(WireRequest request);

    /** Wraps a reusable JDK client. Redirects must be disabled. Limits each response body to 2 MiB. */
    static Transport httpClient(HttpClient client) {
        Objects.requireNonNull(client);
        if (client.followRedirects() != HttpClient.Redirect.NEVER)
            throw new IllegalArgumentException("HTTP redirects must be disabled");
        return request -> {
            byte[] body = request.body();
            var builder = HttpRequest.newBuilder(request.uri()).timeout(request.timeout())
                .method(request.method(), body.length == 0 ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofByteArray(body));
            request.headers().forEach(builder::setHeader);
            var received = new AtomicReference<BoundedBody>();
            var exchange = client.sendAsync(builder.build(), info -> {
                var subscriber = new BoundedBody(info);
                received.set(subscriber);
                return subscriber;
            });
            var result = exchange.handle((response, failure) -> {
                if (failure != null) {
                    var cause = failure instanceof CompletionException ? failure.getCause() : failure;
                    if (cause instanceof CoreException known) throw known;
                    var subscriber = received.get();
                    if (subscriber != null) {
                        var interrupted = subscriber.interrupted();
                        if (interrupted != null) throw interrupted;
                    }
                    throw failure instanceof CompletionException known ? known : new CompletionException(failure);
                }
                return new WireReply(response.statusCode(), BoundedBody.headers(response.headers()), response.body());
            });
            result.whenComplete((ignored, failure) -> {
                if (result.isCancelled()) exchange.cancel(true);
            });
            return result;
        };
    }
}
