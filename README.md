# Avatcado for Java

<img src="https://www.avatcado.com/logo-512.png" width="64" height="64" alt="" />

[![CI](https://github.com/avatcado/avatcado-java/actions/workflows/ci.yml/badge.svg)](https://github.com/avatcado/avatcado-java/actions/workflows/ci.yml) ![Java 17+](https://img.shields.io/badge/Java-17%2B-126544) [![MIT](https://img.shields.io/badge/license-MIT-126544)](LICENSE)

Validate VAT, Australian GST and EORI numbers, read VAT rates, submit checks for later delivery and verify signed webhooks. The Java client exposes immutable records, typed failures and cancellable futures. It uses the JDK HTTP client and Jackson Core. Spring Boot support is [a separate starter](SPRING_BOOT.md).

[API docs](https://docs.avatcado.com) · [Examples](examples) · [Compatibility](COMPATIBILITY.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

## Try a check offline

This repository contains the **0.1.0 release candidate**. Registry publication has not been verified. Install the local candidate from this checkout with JDK 17 or newer and Maven 3.9.

```sh
mvn clean install
cd examples/java
mvn compile org.apache.maven.plugins:maven-dependency-plugin:3.10.0:build-classpath -Dmdep.outputFile=target/classpath
java -cp "target/classes:$(cat target/classpath)" example.Checkout
```

The [checkout example](examples/java/src/main/java/example/Checkout.java) runs four synthetic German VAT checks. The first two print `SIMULATED_REGISTERED` and `SIMULATED_UNREGISTERED`. Neither can establish a customer's registration. Run `example.Checkout malformed` to see when to ask for a correction or `example.Checkout outage` to see when to defer a decision.

Once the package is published, configure [Avatcado Maven](#repository-setup) and add one dependency to your POM.

```xml
<dependency>
  <groupId>com.avatcado</groupId>
  <artifactId>avatcado-java</artifactId>
  <version>0.1.0</version>
</dependency>
```

For Gradle, use `implementation("com.avatcado:avatcado-java:0.1.0")`. Use `mavenLocal()` for a local Maven installation. The [Gradle sample](examples/java/build.gradle) shows a build that isolates the candidate repository.

This [complete example](examples/java/src/main/java/example/Quickstart.java) prints `true` without making any network request.

```java
package example;

import com.avatcado.testing.AvatcadoMock;

public final class Quickstart {
    public static void main(String[] args) {
        var mock = new AvatcadoMock().vat("DE111111111").valid();
        var client = mock.client();
        var result = client.vat().validate("DE111111111");
        System.out.println(result.data().valid());
        mock.verify();
    }
}
```

In a server application, build a single client with `AvatcadoClient.builder().apiKey(System.getenv("AVATCADO_API_KEY")).build()`. Keep the key on your server and inject the client through constructors. Test keys return synthetic answers. Queued jobs require a paid live account with an enabled HTTPS receiver. Never use live credentials in automated tests.

## Repository setup

For a published release, add this block directly under `<project>` in your application's `pom.xml`. Keep your usual repositories for third-party dependencies. Avatcado Maven is public and needs no credentials. Keep your API key out of build configuration.

```xml
<repositories>
  <repository>
    <id>avatcado</id>
    <url>https://www.avatcado.com/maven</url>
    <releases><checksumPolicy>fail</checksumPolicy></releases>
    <snapshots><enabled>false</enabled></snapshots>
  </repository>
</repositories>
```

The Java and Spring examples opt in to this repository with `mvn -Pavatcado-releases compile`. Leave the profile off when testing the local candidate.

For Gradle Kotlin DSL, restrict this repository to the Avatcado group. Gradle can then resolve the JVM core transitively from the same source.

```kotlin
repositories {
    exclusiveContent {
        forRepository { maven { url = uri("https://www.avatcado.com/maven") } }
        filter { includeGroup("com.avatcado") }
    }
    mavenCentral()
}
```

## Decide what to do with an answer

A completed lookup returns `Response<D,M>`. Use `data()` for the answer, `meta()` for how it was obtained, `requestId()` for private support correlation and `rateLimit()` for rate headers.

For a real decision, first check that the returned number and country match the request after normalization. A `meta().mode()` of `test` marks a simulated answer. Never approve or reject a customer with it. `client.hasLiveKeyPrefix()` checks the configured prefix only. Require a live key and a fresh answer from the expected register before relying on `valid()`. The [Spring Boot starter](SPRING_BOOT.md#form-validation) provides this policy for VAT, GST and EORI.

| Outcome | Meaning | Example checkout action |
| --- | --- | --- |
| `data().valid() == true` | A positive answer. Company data may still be absent. | Accept only with matching evidence. |
| `data().valid() == false` | A completed negative answer. | Invite a correction only with matching evidence. |
| `InvalidRequestException` with `invalid_vat_format` or `invalid_eori_format` | The submitted number has invalid syntax. | Ask for a correction. |
| `UnavailableException` or `ConnectionException` | A registry or the connection was unavailable. | Defer the decision and try again later. |
| `InvalidResponseException` | The answer could not be decoded safely. | Escalate or retry a safe lookup. |
| `RateLimitException` | A short burst or a monthly quota was exceeded. | Check `code()`, `error().resetsAt()` and `rateLimit().retryAfter()`. |

A stale answer and a national fallback are distinct. Inspect `meta().sourceStatus()`, `source()`, `cached()` and `stale()`. A requester normally turns off cache and fallback. To accept one of them explicitly, pass `VatOptions.builder().requesterVatNumber("NL111111111B01").cache(true).fallback(false).build()` as the second argument. An omitted setting inherits the API default. Only rely on `consultationNumber()` when the service supplied one.

## Operations

Every method below has a corresponding `Async` suffix that returns a `CompletableFuture` implementing `CompletionStage`. For example, `client.vat().validateAsync(number)` performs a direct check, while `client.vat().submit(number)` queues a job with a signed callback. Cancel the original future to interrupt the active exchange or backoff. Blocking methods restore the interrupt flag and raise `RequestInterruptedException`.

| Service | Methods | Notes |
| --- | --- | --- |
| `client.vat()` | `validate(number)`, `validateBatch(numbers)` | VAT and GST. Batches preserve order, duplicates and mixed outcomes. Up to 50 entries. |
| `client.vat()` | `submit(number)`, `submitBatch(numbers)` | A single job has a separate `data().requestId()`. Inspect batch `accepted()` and `rejected()`. A fully rejected batch has a null ID and sends no event. |
| `client.eori()` | `validate(number)` | Pass `new EoriOptions(false)` for a fresh customs check. |
| `client.rates()` | `list()`, `get("NL")` | Rates are decimal percentage points. |
| `client.webhooks()` | `getConfig()`, `setConfig(url, enabled)`, `deleteConfig()` | Omitting `enabled` turns delivery on, including when updating a disabled configuration. |
| `client.webhooks()` | `test()`, `replayDelivery(id)` | Inspect `data().success()` for the receiver outcome, even after an HTTP 200. Replays use the current receiver. |
| `client.webhooks()` | `listDeliveries(query)`, `getDelivery(id)` | Filter with `DeliveryQuery`. Page with `nextCursor()`. Treat the full delivery and receiver text as sensitive. |

For a mixed batch, match each `BatchItem` as `BatchItem.Checked` or `BatchItem.Failed`. The summary counts negative completed checks among successes. A failed item carries `error().code()`. Pro and Business limits for queued batches are 200 and 1,000 entries respectively.

## Timeouts, retries and tracing

Configure `timeout(Duration)` per attempt and `totalTimeout(Duration)` for all attempts and waiting. Defaults are ten and thirty seconds. Retries are disabled by default. `maxRetries(int)` accepts zero through ten. `maxRetryDelay(Duration)` defaults to five seconds. A required wait beyond the delay cap or remaining budget stops retries.

Reads may retry network errors, timeouts and HTTP 502, 503 or 504. The service can also explicitly reject a request before dispatch with `burst_limit_exceeded`. The SDK only repeats writes after this structured 429 refusal. A lost response to an async submission, test delivery or replay can mean the server already acted. Investigate before repeating it.

The client respects `Retry-After` in seconds or HTTP date form. Malformed or repeated delay headers prevent automatic retries. If an error body is interrupted after the server sends its status, the SDK preserves that status and any rate headers. A partial denial, redirect or quota error cannot trigger a retry.

Use `withRequestId("checkout-42")` on the client to scope a correlation ID. Keep it opaque. `onAttempt` sets the primary observer for the operation, attempt count, status, elapsed time and retry decision. Use `addAttemptListener` to add independent metrics or tracing. Keep each callback quick. Avoid customer data and identifiers in logs or metric tags. `AvatcadoException` preserves structured fields through explicit accessors. API messages and receiver bodies are untrusted.

Pass `httpClient(...)` to reuse a JDK client with redirects disabled or `transport(...)` for a custom asynchronous adapter. The caller owns injected resources. Custom transports receive credentials, must honor cancellation and should dispatch each request once. `baseUrl(...)` accepts the canonical API origin and explicit HTTP loopback gateways.

The JDK transport stops reading responses over 2 MiB. The client also checks this limit before decoding a custom transport's response. Enforce it while reading in custom adapters. An oversized response raises `InvalidResponseException` without an automatic retry.

## Verify signed callbacks

Use `new WebhookVerifier(signingSecret).verify(rawBytes, headers)` with the exact bytes before JSON decoding. Limit the incoming body to 2 MiB while reading it, matching the verifier's limit. Reject duplicate HTTP headers before flattening them. A local HMAC check authenticates the signed timestamp and body with a five minute default window. A custom clock and a tolerance from zero through five minutes are available for deterministic tests.

The [receiver example](examples/java/src/main/java/example/Receiver.java) handles a signed event, a duplicate and a tampered body. Match `WebhookEvent.Completed`, `Failed`, `BatchCompleted` or `Test`. A test event has no job key. For other events, persist `eventKey()` and enqueue the associated work in a single transaction. The example uses an in-memory set for one process. A production receiver needs durable storage shared across instances.

## Offline testing and support

`AvatcadoMock` queues typed fixtures using `vat(number)` or `eori(number)` followed by `valid()`, `invalid()`, `malformed()` or `unavailable()`. Use `respond(Operation, status, envelope)` for other endpoints. Unexpected calls fail immediately and `verify()` rejects unused fixtures.

Read [the developer guide](CONTRIBUTING.md) to run all contract checks, produce Javadoc, test both build systems and exercise Spring Boot. Report security issues through [private disclosure](SECURITY.md).

Maintained by Remco de Jongh. Released under the [MIT license](LICENSE).
