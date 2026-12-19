package com.avatcado;

import java.net.URI;
import java.time.Instant;

/** Webhook configuration. The signing secret is sensitive and should remain server side. */
public record WebhookConfig(URI url, String signingSecret, boolean enabled, Instant createdAt) {
    @Override public String toString() { return "WebhookConfig[redacted]"; }
}
