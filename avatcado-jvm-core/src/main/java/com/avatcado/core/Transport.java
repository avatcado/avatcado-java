package com.avatcado.core;

import java.net.http.*;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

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
            var exchange = client.sendAsync(builder.build(), BoundedBody::new);
            var result = exchange.thenApply(response ->
                new WireReply(response.statusCode(), BoundedBody.headers(response.headers()), response.body()));
            result.whenComplete((ignored, failure) -> {
                if (result.isCancelled()) exchange.cancel(true);
            });
            return result;
        };
    }
}
