# Changelog

## Unreleased

## 0.1.0

- Added the Java client for VAT, GST, EORI, rates, direct and queued batches and webhook management.
- Added a separately versioned JVM core for authentication, HTTP transport, deadline enforcement, retry safety, tracing and raw webhook verification.
- Added the Spring Boot starter, optional Actuator and Micrometer support, local syntax constraints, explicit remote validation and a test annotation.
- Added synthetic contract cases, deterministic mocks and clean consumer checks for Maven, Gradle, Java and Kotlin.
- Distinguished simulated and mismatched answers in Spring registration checks. Added local UID, Norwegian organization number and ABN checksum validation.
- Limited HTTP responses and signed webhook bodies to 2 MiB in the shared JVM core.
- Preserved HTTP refusals when error bodies are interrupted and disabled automatic retries on ambiguous `Retry-After` headers.
- Kept Spring metrics independent of custom Java request observers. Added `hasLiveKeyPrefix()` and `Builder.addAttemptListener(...)` to the Java client.
