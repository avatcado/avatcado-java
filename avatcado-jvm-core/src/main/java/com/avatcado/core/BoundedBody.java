package com.avatcado.core;

import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;

/** Counts chunks before the JDK collector retains them, even without a Content-Length. */
final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
    private final HttpResponse.BodySubscriber<byte[]> bytes = HttpResponse.BodySubscribers.ofByteArray();
    private final HttpResponse.ResponseInfo info;
    private Flow.Subscription subscription;
    private volatile int remaining = WireJson.MAX_PAYLOAD_BYTES;

    BoundedBody(HttpResponse.ResponseInfo info) { this.info = info; }

    @Override public CompletionStage<byte[]> getBody() { return bytes.getBody(); }

    @Override public void onSubscribe(Flow.Subscription value) {
        subscription = value;
        bytes.onSubscribe(value);
    }

    @Override public void onNext(List<ByteBuffer> buffers) {
        if (remaining < 0) return;
        for (var buffer : buffers) {
            remaining -= buffer.remaining();
            if (remaining < 0) {
                bytes.onError(invalidResponse(false));
                subscription.cancel();
                return;
            }
        }
        bytes.onNext(buffers);
    }

    @Override public void onError(Throwable error) {
        // A truncated error must not turn a known refusal into a retryable connection failure.
        if (remaining >= 0) bytes.onError(info.statusCode() >= 300 ? invalidResponse(true) : error);
    }

    static Map<String, String> headers(HttpHeaders headers) {
        var result = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        headers.map().forEach((key, values) -> result.put(key, String.join(",", values)));
        return result;
    }

    // The JDK may complete the overall exchange exceptionally before it
    // propagates the read error to the subscriber. Preserve received status
    // and throttling headers on either path. Never retry an oversized body.
    CoreException interrupted() {
        if (remaining < 0) return invalidResponse(false);
        return info.statusCode() >= 300 ? invalidResponse(true) : null;
    }

    private CoreException invalidResponse(boolean interrupted) {
        var headers = headers(info.headers());
        var limit = RateLimit.parse(headers);
        boolean retry = interrupted && AvatcadoCore.transientStatus(info.statusCode()) && limit.validDelay(headers);
        return new CoreException("invalid_response", info.statusCode(), Map.of(), Map.of(), limit, retry);
    }

    @Override public void onComplete() { if (remaining >= 0) bytes.onComplete(); }
}
