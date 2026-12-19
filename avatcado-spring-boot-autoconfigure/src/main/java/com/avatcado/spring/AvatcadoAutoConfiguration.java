package com.avatcado.spring;

import com.avatcado.AvatcadoClient;
import com.avatcado.WebhookVerifier;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.endpoint.SanitizingFunction;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers only missing Avatcado components. No registry request is performed during startup. */
@AutoConfiguration
@ConditionalOnClass(AvatcadoClient.class)
@ConditionalOnProperty(prefix = "avatcado", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AvatcadoProperties.class)
public class AvatcadoAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    AvatcadoClient avatcadoClient(AvatcadoProperties settings, ObjectProvider<AvatcadoClientCustomizer> customizers) {
        if (settings.apiKey() == null || settings.apiKey().isBlank())
            throw new IllegalStateException("Set avatcado.api-key or supply an AvatcadoClient bean");
        var builder = AvatcadoClient.builder().apiKey(settings.apiKey()).baseUrl(settings.baseUrl())
            .timeout(settings.timeout()).totalTimeout(settings.totalTimeout())
            .maxRetries(settings.maxRetries()).maxRetryDelay(settings.maxRetryDelay());
        customizers.orderedStream().forEach(customizer -> customizer.customize(builder));
        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "avatcado", name = "webhook-secret")
    WebhookVerifier avatcadoWebhookVerifier(AvatcadoProperties settings) {
        return new WebhookVerifier(settings.webhookSecret(), Clock.systemUTC(), settings.webhookTolerance());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "avatcado", name = "remote-validation-enabled", havingValue = "true")
    RegistryChecks avatcadoRegistryChecks(AvatcadoClient client) {
        return new RegistryChecks(client);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    @ConditionalOnProperty(prefix = "avatcado", name = "metrics-enabled", havingValue = "true")
    static class Metrics {
        @Bean
        AvatcadoClientCustomizer avatcadoMetrics(ObjectProvider<MeterRegistry> meters) {
            return builder -> {
                var registry = meters.getIfUnique();
                if (registry != null) {
                    builder.addAttemptListener(attempt -> Timer.builder("avatcado.http.duration")
                        .tag("operation", attempt.operation().name().toLowerCase(Locale.ROOT))
                        .tag("status", Integer.toString(attempt.status()))
                        .register(registry).record(attempt.elapsed()));
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(Endpoint.class)
    static class Actuator {
        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(prefix = "avatcado", name = "actuator-enabled", havingValue = "true")
        AvatcadoEndpoint avatcadoEndpoint(AvatcadoProperties settings) {
            return new AvatcadoEndpoint(settings);
        }

        @Bean
        @ConditionalOnMissingBean(name = "avatcadoSanitizer")
        SanitizingFunction avatcadoSanitizer() {
            return data -> {
                String key = data.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                if (key.endsWith("avatcadoapikey") || key.endsWith("avatcadowebhooksecret"))
                    return data.withSanitizedValue();
                return data;
            };
        }
    }
}
