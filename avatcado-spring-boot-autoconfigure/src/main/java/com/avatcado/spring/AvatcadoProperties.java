package com.avatcado.spring;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration under the avatcado prefix.
 * @param enabled Enable Avatcado client auto-configuration.
 * @param apiKey Server-side Avatcado API key. Supply this value from a secret provider.
 * @param baseUrl Canonical API origin or explicit loopback test gateway.
 * @param timeout Time budget for one HTTP exchange, including the body.
 * @param totalTimeout Total budget for all exchanges and retry delays.
 * @param maxRetries Maximum extra attempts for safe transient failures, from zero to ten.
 * @param maxRetryDelay Skip the retry when its required delay would exceed this duration.
 * @param webhookSecret Optional server-side webhook signing secret. Enables the verifier bean.
 * @param webhookTolerance Maximum webhook clock skew in either direction, up to five minutes.
 * @param remoteValidationEnabled Allow explicit remote VAT and EORI checks and their corresponding annotations.
 * @param metricsEnabled Record HTTP attempt timers when a Micrometer registry is available.
 * @param actuatorEnabled Enable the local configuration summary endpoint when Actuator is installed.
 */
@ConfigurationProperties("avatcado")
public record AvatcadoProperties(
        @DefaultValue("true") boolean enabled,
        String apiKey,
        @DefaultValue("https://api.avatcado.com") URI baseUrl,
        @DefaultValue("10s") Duration timeout,
        @DefaultValue("30s") Duration totalTimeout,
        @DefaultValue("0") int maxRetries,
        @DefaultValue("5s") Duration maxRetryDelay,
        String webhookSecret,
        @DefaultValue("5m") Duration webhookTolerance,
        @DefaultValue("false") boolean remoteValidationEnabled,
        @DefaultValue("false") boolean metricsEnabled,
        @DefaultValue("false") boolean actuatorEnabled) {
    @Override public String toString() { return "AvatcadoProperties[redacted]"; }
}
