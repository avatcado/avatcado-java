# Contributing

Use JDK 17 or newer, Maven 3.9, Gradle 9 and Python 3.10 or newer. The first build resolves public dependencies. No service credentials are required. The JDK transport tests bind a temporary server on `127.0.0.1` and send only synthetic data.

## Work locally

Start with a failing test that describes the behavior you want to change. Keep API behavior in the shared JVM core and high-level models in the Java module. Keep Spring imports out of both. Run the core and Java tests with `mvn -pl avatcado-java -am test` or every module with `mvn clean verify`.

Exercise the complete local candidate workflow from the repository root.

```sh
mvn -Pdistribution -Dmaven.repo.local="$PWD/.build/m2" clean install
python3 scripts/test-gates.py
python3 scripts/verify-consumers.py
```

The distribution profile builds sources and documentation. Browse `avatcado-java/target/apidocs/index.html`. The verification script checks installed POM and JAR contents, copies candidates to a fresh repository, compiles and runs standalone Maven and Gradle programs, then exercises the Java and Kotlin Spring applications. Pass `--offline` once the dependencies are cached. Override `MVN` or `GRADLE` to select a local executable.

Run `mvn -Dspring-boot.version=3.5.16 clean verify` for the older supported Spring line. Run the distribution build again before verification so that all archives and test evidence belong to one candidate.

CI resolves both Spring versions in `Verify package`. Every matrix job checks the SHA-256 of that attempt's third-party JARs and POMs before running `mvn -o clean verify` in a clean checkout. After a [Maven Central rate limit](https://central.sonatype.org/faq/429-error/), wait for access to return and rerun the full workflow. A partial rerun cannot reuse a previous attempt's cache.

## Contract tests

The versioned [fixture](tests/fixtures/contract-v1.json) contains synthetic API calls and signed events. Update it from the reviewed API contract and check the matching Java adapter whenever the API evolves. Avoid real identifiers, keys and receiver addresses in tests and issue reports.

The standalone [gateway consumer](avatcado-java/src/test/java/com/avatcado/GatewayCheck.java) is for an isolated installed-package test. It requires `AVATCADO_BASE_URL` pointing to an explicit HTTP endpoint on `127.0.0.1` with a port. It uses only a public synthetic credential. The gateway must verify the intended revision, enforce the complete request allowlist and return the approved callback set. The consumer fails if the endpoint, fixture or response does not match. Running this program against a mock does not verify a deployment.

## Before opening a pull request

Update runnable examples, Javadoc, the changelog and compatibility notes. Add tests for cancellation and ambiguous writes when changing transport behavior. Include local results and identify any checks that still need trusted infrastructure. Never attach credentials, actual validation data or unredacted delivery records.

CI checks public artifacts without release permissions. Publishing requires separately verified registry ownership, compatibility with prior releases, successful protected integration checks tied to the candidate digests and an independent installation check from the registry.
