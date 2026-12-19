# Spring Boot starter

Use `com.avatcado:avatcado-spring-boot-starter:0.1.0` with Spring Boot dependency management. For application tests add `com.avatcado:avatcado-spring-boot-starter-test:0.1.0` in test scope. These are local candidate coordinates until publication is verified. Install the repository once with `mvn clean install`.

For a published release, use the [Avatcado Maven](README.md#repository-setup) repository for the starter and its test helpers. The examples enable it with `-Pavatcado-releases`. Your application can still use Spring Boot dependency management and its existing dependency repositories.

The [Java sample](examples/spring-java) and [Kotlin sample](examples/spring-kotlin) are standalone Spring applications using ordinary constructor or bean injection. Their bundled configuration selects an offline transport. Both recognize a simulated positive answer and defer an outage.

From either sample directory, compile with `mvn compile org.apache.maven.plugins:maven-dependency-plugin:3.10.0:build-classpath -Dmdep.outputFile=target/classpath` and run `java -cp "target/classes:$(cat target/classpath)" example.Application` for Java or `example.ApplicationKt` for Kotlin.

## Configuration

Inject `AvatcadoClient` through a constructor. Add the following to `application.yml` and supply credentials through a secret provider. The starter publishes Spring configuration metadata for IntelliJ completion.

```yaml
avatcado:
  api-key: ${AVATCADO_API_KEY}
  timeout: 2s
  total-timeout: 5s
  max-retries: 1
  max-retry-delay: 1s
  remote-validation-enabled: false
  metrics-enabled: false
  actuator-enabled: false
```

Set `avatcado.webhook-secret` only if the application receives callbacks. Inject `WebhookVerifier` and give it the exact unmodified bytes and verified single-valued headers. The default `avatcado.webhook-tolerance` is five minutes.

A missing API key fails startup unless you supply an `AvatcadoClient` bean. Set `avatcado.enabled=false` to disable auto-configuration. Define `AvatcadoClientCustomizer` beans to configure the transport or tracing. They run in Spring order after properties are applied. A supplied client or verifier bean takes precedence over its corresponding default.

## Form validation

`@VatNumber` checks VAT or GST format locally, including Swiss and Liechtenstein UID, Norwegian organization number and Australian ABN checksums. `@EoriNumber` checks customs registration syntax. Both allow null. Combine with `@NotBlank` when required. Local validation never sends a request.

Set `avatcado.remote-validation-enabled=true` to inject `RegistryChecks`. Call `checks.vat(number)` or `checks.eori(number)` from a blocking service. The service requests fresh data and disables VAT fallback. Choose an action for each result.

| Result | Action |
| --- | --- |
| `REGISTERED`, `UNREGISTERED` | Use the confirmed answer. These require a live key prefix, a matching normalized number and country, and fresh evidence from the primary register. |
| `SIMULATED_REGISTERED`, `SIMULATED_UNREGISTERED` | Display the test outcome. Never approve or reject a real registration with it. |
| `MALFORMED` | Ask the customer to correct the input. |
| `UNAVAILABLE` | Defer the decision. A registry outage, transport failure or rate limit prevented a check. |
| `REVIEW_REQUIRED` | Inspect the integration before deciding. Examples include mismatched numbers, unexpected sources, cached replies and malformed successful responses. |

Test keys and `AvatcadoMock` return simulated results. A live-looking reply with an unrecognized or test key prefix requires review. The match accounts for Greek customs numbers normalized to `GR` and for `CH` and `LI` sharing the Swiss register. Authentication and permission errors propagate to the caller.

`@RegisteredVat` and `@RegisteredEori` opt a field into blocking remote validation. The property must also be enabled. An unregistered or malformed number causes a constraint violation. An outage, simulated answer or uncertain evidence raises a `ValidationException`. Prefer the explicit service whenever application code needs to distinguish those outcomes. Keep remote checks off event-loop threads.

## Observability and tests

Opt into `avatcado.metrics-enabled` with Micrometer on the classpath and an available `MeterRegistry`. The `avatcado.http.duration` timer tags the operation and HTTP status. It runs alongside a custom `onAttempt` observer. Add Spring Boot Actuator and enable `avatcado.actuator-enabled` to register the read-only `avatcado` endpoint. Expose it deliberately behind normal management access controls. Reading it never makes a registry request. The starter supplies a sanitizer for the API key and signing secret.

Add `@MockAvatcado` to a Spring test and inject `AvatcadoMock` alongside the client under test. Queue `mock.vat("DE111111111").valid()` or `mock.eori("GB111111111111").unavailable()`. The test listener verifies all expected calls and resets the queue per method. Keep tests sharing one Spring context sequential or use separate contexts. See the [executable annotation example](avatcado-spring-boot-starter-test/src/test/java/com/avatcado/spring/testing/MockAvatcadoTest.java).
