package com.avatcado;

import com.avatcado.core.Operation;
import java.net.URI;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Webhook management. Use WebhookVerifier separately for incoming signed events. */
public final class WebhooksService {
    private final AvatcadoClient client;

    WebhooksService(AvatcadoClient client) { this.client = client; }

    /** Retrieves the current receiver and sensitive signing secret. */
    public Response<WebhookConfig, RequestInfo> getConfig() {
        return AvatcadoClient.await(getConfigAsync());
    }

    /** Retrieves the current receiver and sensitive signing secret. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<WebhookConfig, RequestInfo>> getConfigAsync() {
        return client.call(Operation.GET_WEBHOOK_CONFIG, Map.of(), Decoder::config);
    }

    /** Configures an HTTPS receiver and enables delivery, including on an existing configuration. */
    public Response<WebhookConfig, RequestInfo> setConfig(URI url) {
        return AvatcadoClient.await(setConfigAsync(url));
    }

    /** Configures an HTTPS receiver and enables delivery, including on an existing configuration. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<WebhookConfig, RequestInfo>> setConfigAsync(URI url) {
        return client.call(Operation.PUT_WEBHOOK_CONFIG, Map.of("url", url.toString()), Decoder::config);
    }

    /** Configures an HTTPS receiver and explicit delivery state. */
    public Response<WebhookConfig, RequestInfo> setConfig(URI url, boolean enabled) {
        return AvatcadoClient.await(setConfigAsync(url, enabled));
    }

    /** Configures an HTTPS receiver and explicit delivery state. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<WebhookConfig, RequestInfo>> setConfigAsync(URI url, boolean enabled) {
        return client.call(Operation.PUT_WEBHOOK_CONFIG, Map.of("url", url.toString(), "enabled", enabled), Decoder::config);
    }

    /** Removes the webhook configuration. */
    public Response<Deletion, RequestInfo> deleteConfig() {
        return AvatcadoClient.await(deleteConfigAsync());
    }

    /** Removes the webhook configuration. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<Deletion, RequestInfo>> deleteConfigAsync() {
        return client.call(Operation.DELETE_WEBHOOK_CONFIG, Map.of(), Decoder::deletion);
    }

    /** Sends a test callback. Inspect the returned receiver outcome. */
    public Response<DeliveryOutcome, RequestInfo> test() {
        return AvatcadoClient.await(testAsync());
    }

    /** Sends a test callback. Inspect the returned receiver outcome. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<DeliveryOutcome, RequestInfo>> testAsync() {
        return client.call(Operation.TEST_WEBHOOK, Map.of(), Decoder::outcome);
    }

    /** Lists recorded attempts with optional paging and status filters. Uses server defaults. */
    public Response<DeliveryPage, RequestInfo> listDeliveries() {
        return AvatcadoClient.await(listDeliveriesAsync());
    }

    /** Lists recorded attempts with optional paging and status filters. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<DeliveryPage, RequestInfo>> listDeliveriesAsync() {
        return listDeliveriesAsync(DeliveryQuery.defaults());
    }

    /** Lists recorded attempts with optional paging and status filters. */
    public Response<DeliveryPage, RequestInfo> listDeliveries(DeliveryQuery query) {
        return AvatcadoClient.await(listDeliveriesAsync(query));
    }

    /** Lists recorded attempts with optional paging and status filters. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<DeliveryPage, RequestInfo>> listDeliveriesAsync(DeliveryQuery query) {
        return client.call(Operation.LIST_WEBHOOK_DELIVERIES, query.arguments(), Decoder::deliveries);
    }

    /** Reads one attempt including sensitive signed payload and untrusted receiver text. */
    public Response<DeliveryDetail, RequestInfo> getDelivery(UUID id) {
        return AvatcadoClient.await(getDeliveryAsync(id));
    }

    /** Reads one attempt including sensitive signed payload and untrusted receiver text. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<DeliveryDetail, RequestInfo>> getDeliveryAsync(UUID id) {
        return client.call(Operation.GET_WEBHOOK_DELIVERY, Map.of("id", id.toString()), Decoder::detail);
    }

    /** Delivers the recorded payload again to the current receiver. */
    public Response<DeliveryOutcome, RequestInfo> replayDelivery(UUID id) {
        return AvatcadoClient.await(replayDeliveryAsync(id));
    }

    /** Delivers the recorded payload again to the current receiver. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<DeliveryOutcome, RequestInfo>> replayDeliveryAsync(UUID id) {
        return client.call(Operation.REPLAY_WEBHOOK_DELIVERY, Map.of("id", id.toString()), Decoder::outcome);
    }
}
