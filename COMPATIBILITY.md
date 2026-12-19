# Compatibility and versioning

| Component | Candidate | Runtime | Local evidence |
| --- | --- | --- | --- |
| `avatcado-jvm-core` | 0.1.0 | Java 17+ | JDK 17, 21 and 25, Java 17 bytecode, Jackson Core 2.21.5 |
| `avatcado-java` | 0.1.0 | Java 17+, JVM core 0.1.0 | Maven 3.9.16 and Gradle 9.3.1 consumers |
| Spring Boot modules | 0.1.0 | Java 17+, Java SDK 0.1.0 | Spring Boot 3.5.16 and 4.1.1 on JDK 17, 21 and 25 |
| Spring examples | 0.1.0 | Java 17+ | Java and Kotlin 2.3.21 applications on Boot 3.5.16 and 4.1.1 with JDK 21 |

The plain Java artifact uses the JDK HTTP client and the separately versioned JVM core. The core is shared infrastructure for JVM clients. Each language owns its high-level types. Only a client version actually tested against a core candidate is eligible for promotion. Test all supported clients before releasing a new core version.

This is the initial candidate. A previous published Java artifact has not been verified. A release must have independent registry and protected integration evidence. A successful local build establishes compatibility only for the tested artifacts.

## Updating an earlier local candidate

Reinstall all six Maven modules together. Recompile exhaustive Java switches and Kotlin `when` expressions over `RegistryChecks.Status`. Handle `SIMULATED_REGISTERED` and `SIMULATED_UNREGISTERED` as test outcomes and `REVIEW_REQUIRED` as an unresolved decision. The [Spring guide](SPRING_BOOT.md#form-validation) explains the policy. Tests that used `AvatcadoMock` to satisfy a remote validation annotation should assert simulated outcomes through `RegistryChecks` or expect a `ValidationException` from that annotation.

The Java client's typed API still returns the wire `valid` flag in test mode. The local Spring constraints now reject invalid Swiss, Liechtenstein, Norwegian and Australian checksums before dispatch. The shared core rejects responses and signed callback bodies larger than 2 MiB. Apply that limit at the receiver before buffering.

## Policy

Versions follow semantic versioning. Patch releases maintain public signatures and correct behavior. Minor releases add compatible features. Breaking changes require an explicit migration guide and a new major version after 1.0. Before 1.0 any intentional breaking change requires a new minor release and migration notes.

Deprecations include a replacement, a changelog entry and a removal target. Keep the old API through at least one subsequent minor release and remove it only at a documented breaking boundary. Emergency security fixes may require faster action and a published advisory.

Unknown optional JSON fields do not invalidate existing data. The Java records expose the known contract. Unknown source statuses become `UNKNOWN`. Invalid mandatory fields fail decoding. Review newly introduced event types, required fields and enum additions before upgrading exhaustive application handlers.
