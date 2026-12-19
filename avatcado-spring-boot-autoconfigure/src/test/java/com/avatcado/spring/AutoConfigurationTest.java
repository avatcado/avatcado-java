package com.avatcado.spring;

import static org.assertj.core.api.Assertions.*;

import com.avatcado.AvatcadoClient;
import com.avatcado.WebhookVerifier;
import com.avatcado.core.*;
import com.avatcado.testing.AvatcadoMock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.actuate.endpoint.*;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AutoConfigurationTest {
    private static final String KEY = "avat_test_sdk_fixture";
    private final ApplicationContextRunner context = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AvatcadoAutoConfiguration.class));

    @Test void defaultRequiresKeyButDisabledConfigurationDoesNothing() {
        context.run(ctx -> assertThat(ctx.getStartupFailure()).hasStackTraceContaining("avatcado.api-key"));
        context.withPropertyValues("avatcado.enabled=false", "avatcado.webhook-secret=test").run(ctx ->
            assertThat(ctx).hasNotFailed().doesNotHaveBean(AvatcadoClient.class)
                .doesNotHaveBean(WebhookVerifier.class).doesNotHaveBean(RegistryChecks.class));
    }

    @Test void clientAndVerifierOverridesDoNotRequireCredentials() {
        var existing = new AvatcadoMock().client();
        var verifier = new WebhookVerifier("test");
        context.withBean(AvatcadoClient.class, () -> existing).withBean(WebhookVerifier.class, () -> verifier)
            .run(ctx -> {
                assertThat(ctx).hasNotFailed().hasSingleBean(AvatcadoClient.class).hasSingleBean(WebhookVerifier.class);
                assertThat(ctx.getBean(AvatcadoClient.class)).isSameAs(existing);
                assertThat(ctx.getBean(WebhookVerifier.class)).isSameAs(verifier);
            });
    }

    @Test void invalidSettingsFailSafely() {
        for (String invalid : List.of("timeout=0s", "total-timeout=-1s", "max-retries=11",
                "max-retry-delay=0ms", "base-url=https://untrusted.example.test", "webhook-tolerance=301s")) {
            context.withPropertyValues("avatcado.api-key=" + KEY, "avatcado.webhook-secret=confidential", "avatcado." + invalid)
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasStackTraceContaining("Exception");
                    assertThat(ctx.getStartupFailure().toString()).doesNotContain(KEY, "confidential");
                });
        }
    }

    @Test void bindsPropertiesAndCustomizesClient() {
        var captured = new AtomicReference<WireRequest>();
        var attempts = new AtomicInteger();
        var mock = new AvatcadoMock().vat("DE111111111").valid();
        context.withPropertyValues("avatcado.api-key=" + KEY, "avatcado.timeout=850ms", "avatcado.total-timeout=3s",
                "avatcado.max-retries=1", "avatcado.max-retry-delay=1s", "avatcado.webhook-secret=confidential")
            .withBean(AvatcadoClientCustomizer.class, () -> builder -> builder.transport(request -> {
                captured.set(request);
                if (attempts.incrementAndGet() == 1) return CompletableFuture.completedFuture(
                    new WireReply(503, Map.of("Retry-After", "0"), new byte[0]));
                return mock.send(request);
            }))
            .run(ctx -> {
                assertThat(ctx).hasSingleBean(AvatcadoClient.class).hasSingleBean(WebhookVerifier.class)
                    .doesNotHaveBean(RegistryChecks.class).doesNotHaveBean(AvatcadoEndpoint.class);
                assertThat(ctx.getBean(AvatcadoProperties.class).toString()).doesNotContain(KEY, "confidential");
                assertThat(ctx.getBean(AvatcadoClient.class).vat().validate("DE111111111").data().valid()).isTrue();
                assertThat(attempts.get()).isEqualTo(2);
                assertThat(captured.get().timeout()).isEqualTo(Duration.ofMillis(850));
                mock.verify();
            });
    }

    @Test void starterWorksWithoutActuatorAndMetrics() {
        context.withPropertyValues("avatcado.api-key=" + KEY, "avatcado.actuator-enabled=true", "avatcado.metrics-enabled=true")
            .withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate", "io.micrometer.core"))
            .run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(AvatcadoClient.class));
    }

    @Test void optionalTelemetryAvoidsIdentifiers() {
        var mock = new AvatcadoMock().vat("DE111111111").valid();
        var meters = new SimpleMeterRegistry();
        var observed = new AtomicInteger();
        context.withPropertyValues("avatcado.api-key=" + KEY, "avatcado.actuator-enabled=true",
                "avatcado.metrics-enabled=true", "avatcado.webhook-secret=confidential")
            .withBean(SimpleMeterRegistry.class, () -> meters)
            .withBean(AvatcadoClientCustomizer.class, () -> builder -> builder.transport(mock).onAttempt(attempt -> {
                observed.incrementAndGet();
                throw new IllegalStateException("Telemetry backend unavailable");
            }))
            .run(ctx -> {
                var client = ctx.getBean(AvatcadoClient.class);
                var endpoint = ctx.getBean(AvatcadoEndpoint.class);
                assertThat(endpoint.configuration().toString()).doesNotContain(KEY, "confidential");
                assertThat(mock.callCount()).isZero();
                client.withRequestId("private").vat().validate("DE111111111");
                assertThat(observed.get()).isEqualTo(1);
                var timer = meters.get("avatcado.http.duration").timer();
                assertThat(timer.count()).isEqualTo(1);
                assertThat(timer.getId().getTags().toString()).doesNotContain(KEY, "DE111111111", "private");
                var sanitizer = ctx.getBean("avatcadoSanitizer", SanitizingFunction.class);
                for (String key : List.of("avatcado.api-key", "AVATCADO_WEBHOOK_SECRET", "avatcado.apiKey")) {
                    var value = new SanitizableData(null, key, KEY);
                    assertThat(sanitizer.apply(value).getValue()).isEqualTo(SanitizableData.SANITIZED_VALUE);
                }
            });
    }

    @Test void publishedMetadataMatchesEveryConfigurationProperty() throws Exception {
        try (var stream = AvatcadoProperties.class.getResourceAsStream("/META-INF/spring-configuration-metadata.json")) {
            assertThat(stream).isNotNull();
            var metadata = WireJson.readObject(stream.readAllBytes());
            var entries = (List<?>) metadata.get("properties");
            for (var field : AvatcadoProperties.class.getRecordComponents()) {
                var key = "avatcado." + field.getName().replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT);
                assertThat(entries.stream().filter(item -> key.equals(((Map<?, ?>) item).get("name"))).count()).isEqualTo(1);
            }
        }
        try (var stream = AvatcadoProperties.class.getResourceAsStream(
                "/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")) {
            assertThat(stream).isNotNull();
            assertThat(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).contains(AvatcadoAutoConfiguration.class.getName());
        }
    }
}
