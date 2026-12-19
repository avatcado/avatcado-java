package com.avatcado.spring;

import static org.assertj.core.api.Assertions.*;

import com.avatcado.AvatcadoClient;
import com.avatcado.core.Operation;
import com.avatcado.testing.AvatcadoMock;
import jakarta.validation.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class ValidationTest {
    record Local(@VatNumber String vat, @EoriNumber String eori) {}
    record Remote(@RegisteredVat String vat, @RegisteredEori String eori) {}

    private final AvatcadoMock mock = new AvatcadoMock();
    private String key = "avat_test_sdk_fixture";
    private final ApplicationContextRunner context = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AvatcadoAutoConfiguration.class))
        .withBean(AvatcadoClient.class, () -> fixtureClient(key))
        .withBean(LocalValidatorFactoryBean.class, LocalValidatorFactoryBean::new);

    @ParameterizedTest
    @ValueSource(strings = {"DE 111.111.111", "EL123456789", "CHE-123.456.788 MWST", "LI123456788",
        "NO123456785MVA", "ABN51824753556", "NL111111111B01", "IE1234567AB", "XI123456789", "RO12"})
    void formatChecksRecognizeNormalizedNumbers(String number) {
        assertThat(NumberFormats.vat(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHE-123.456.789 MWST", "LI123456789", "NO123456789MVA", "ABN51824753557",
        "CH000000030", "NO000000060", "AU00000000000"})
    void unsupportedChecksumsStopBeforeAnyRequest(String number) {
        assertThat(NumberFormats.vat(number)).isFalse();
        assertThat(new RegistryChecks(mock.client()).vat(number)).isEqualTo(RegistryChecks.Status.MALFORMED);
        assertThat(mock.callCount()).isZero();
    }

    @Test void localConstraintsAreAlwaysOfflineAndAllowNull() {
        context.run(ctx -> {
            var validator = ctx.getBean(Validator.class);
            assertThat(validator.validate(new Local(null, null))).isEmpty();
            assertThat(validator.validate(new Local("DE123", "GB123"))).hasSize(2);
            assertThat(validator.validate(new Local("ATU12345678", "EL123456789"))).isEmpty();
            assertThat(validator.validate(new Local(" ", "XX123"))).hasSize(2);
            assertThat(validator.validate(new Local("GB123456789", "gb-123456789012"))).isEmpty();
            assertThat(mock.callCount()).isZero();
        });
    }

    @Test void remoteAnnotationsRequireExplicitOptIn() {
        context.run(ctx -> {
            var validator = ctx.getBean(Validator.class);
            assertThatThrownBy(() -> validator.validate(new Remote("DE111111111", null)))
                .isInstanceOf(ValidationException.class).hasStackTraceContaining("remote-validation-enabled");
            assertThat(mock.callCount()).isZero();
        });
    }

    private void answer(boolean customs, String number, String country, boolean valid, String source,
                        Map<String, Object> metadata) {
        var data = new HashMap<String, Object>();
        data.put(customs ? "eori_number" : "vat_number", number);
        data.put("country_code", country);
        data.put("valid", valid);
        data.put("company", null);
        data.put("requested_at", "2026-01-15T12:00:00Z");
        var meta = new HashMap<String, Object>(Map.of("request_id", "fixture", "source", source,
            "source_status", "live", "cached", false, "stale", false));
        meta.putAll(metadata);
        mock.respond(customs ? Operation.VALIDATE_EORI_NUMBER : Operation.VALIDATE_VAT_NUMBER, 200,
            Map.of("data", data, "meta", meta));
    }

    private AvatcadoClient fixtureClient(String key) {
        return AvatcadoClient.builder().apiKey(key).transport(mock).build().withRequestId("test");
    }

    @Test void explicitChecksReportSimulationWithoutAuthorizingRegistration() {
        mock.vat("DE111111111").valid().vat("DE000000000").invalid()
            .eori("GB111111111111").valid().eori("NL000000000").invalid();
        var checks = new RegistryChecks(mock.client());
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.SIMULATED_REGISTERED);
        assertThat(checks.vat("DE000000000")).isEqualTo(RegistryChecks.Status.SIMULATED_UNREGISTERED);
        assertThat(checks.eori("GB111111111111")).isEqualTo(RegistryChecks.Status.SIMULATED_REGISTERED);
        assertThat(checks.eori("NL000000000")).isEqualTo(RegistryChecks.Status.SIMULATED_UNREGISTERED);
        mock.verify();
    }

    @Test void annotationsCannotAcceptAValidSimulationOrRejectARealCustomerBasedOnAStub() {
        mock.vat("DE111111111").valid().eori("NL000000000").invalid();
        answer(false, "DE000000000", "DE", true, "vies", Map.of());
        context.withPropertyValues("avatcado.remote-validation-enabled=true").run(ctx -> {
            var validator = ctx.getBean(Validator.class);
            for (var input : List.of(new Remote("DE111111111", null), new Remote(null, "NL000000000"))) {
                assertThatThrownBy(() -> validator.validate(input)).isInstanceOf(ValidationException.class)
                    .hasStackTraceContaining("Simulated");
            }
            assertThatThrownBy(() -> validator.validate(new Remote("DE111111111", null)))
                .isInstanceOf(ValidationException.class).hasStackTraceContaining("requires review");
            mock.verify();
        });
    }

    @Test void testAndUnknownCredentialsCannotApproveAnUntaggedLiveReply() {
        for (String key : List.of("avat_test_sdk_fixture", "vtly_test_sdk_fixture", "unknown", "avat_live_")) {
            answer(false, "DE111111111", "DE", true, "vies", Map.of());
            assertThat(new RegistryChecks(fixtureClient(key)).vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        }
        mock.verify();
    }

    @Test void onlyFreshMatchingPrimaryRegistryRepliesCanSettleARegistration() {
        var checks = new RegistryChecks(fixtureClient("avat_live_fixture"));
        for (var extra : List.<Map<String, Object>>of(Map.of("mode", "other"), Map.of("mode", "test"),
                Map.of("source_status", "future"), Map.of("source_status", "fallback"), Map.of("stale", true),
                Map.of("cached", true), Map.of("cached_at", "2026-01-15T12:00:00Z"))) {
            answer(false, "DE111111111", "DE", true, "vies", extra);
            assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        }
        for (String source : List.of("test", "hmrc", "unknown")) {
            answer(false, "DE111111111", "DE", false, source, Map.of());
            assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        }
        answer(false, "DE000000000", "DE", true, "vies", Map.of());
        answer(false, "DE111111111", "IT", false, "vies", Map.of());
        answer(true, "GB111111111111", "GB", true, "ec_eos", Map.of());
        answer(true, "GR111111111", "GR", false, "ec_eos", Map.of());
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        assertThat(checks.eori("GB111111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        assertThat(checks.eori("GR000000000")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        mock.verify();
    }

    @Test void normalizeInputAndRespectSharedSwissRegistryAndGreekCustomsPrefixes() {
        var checks = new RegistryChecks(fixtureClient("vtly_live_fixture"));
        answer(false, "CH123456788", "LI", true, "bfs", Map.of());
        answer(false, "CH123456788", "CH", false, "bfs", Map.of());
        answer(false, "NO123456785", "NO", true, "brreg", Map.of());
        answer(false, "AU51824753556", "AU", true, "abr", Map.of());
        answer(false, "GB123456789", "GB", true, "hmrc", Map.of());
        answer(true, "GR111111111", "GR", false, "ec_eos", Map.of());
        assertThat(checks.vat("LI123456788")).isEqualTo(RegistryChecks.Status.REGISTERED);
        assertThat(checks.vat("CHE-123.456.788 MWST")).isEqualTo(RegistryChecks.Status.UNREGISTERED);
        assertThat(checks.vat("no 123 456 785 mva")).isEqualTo(RegistryChecks.Status.REGISTERED);
        assertThat(checks.vat("ABN 51824753556")).isEqualTo(RegistryChecks.Status.REGISTERED);
        assertThat(checks.vat("gb123456789")).isEqualTo(RegistryChecks.Status.REGISTERED);
        assertThat(checks.eori("el 111.111.111")).isEqualTo(RegistryChecks.Status.UNREGISTERED);
        mock.verify();
    }

    @Test void distinguishDamagedRepliesFromOutagesAndPropagateCredentialErrors() {
        var checks = new RegistryChecks(fixtureClient("avat_live_fixture"));
        mock.respond(Operation.VALIDATE_VAT_NUMBER, 200, Map.of());
        mock.respond(Operation.VALIDATE_VAT_NUMBER, 500, Map.of("error", Map.of("code", "internal_error")));
        mock.respond(Operation.VALIDATE_VAT_NUMBER, 503, Map.of());
        mock.respond(Operation.VALIDATE_VAT_NUMBER, 401, Map.of("error", Map.of("code", "unauthorized")));
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.REVIEW_REQUIRED);
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.UNAVAILABLE);
        assertThat(checks.vat("DE111111111")).isEqualTo(RegistryChecks.Status.UNAVAILABLE);
        assertThatThrownBy(() -> checks.vat("DE111111111")).isInstanceOf(com.avatcado.AuthenticationException.class);
        mock.verify();
    }

    @Test void optedInChecksDistinguishMalformedInvalidAndUnavailable() {
        answer(false, "DE000000000", "DE", false, "vies", Map.of());
        answer(false, "DE111111111", "DE", true, "vies", Map.of());
        mock.vat("DE999999999").unavailable();
        answer(true, "GB111111111111", "GB", true, "hmrc", Map.of());
        mock.eori("NL999999999").unavailable();
        key = "avat_live_fixture";
        context.withPropertyValues("avatcado.remote-validation-enabled=true").run(ctx -> {
            var validator = ctx.getBean(Validator.class);
            assertThat(validator.validate(new Remote("DE123", null))).hasSize(1);
            assertThat(mock.callCount()).isZero();
            assertThat(validator.validate(new Remote("DE000000000", null))).hasSize(1);
            assertThat(validator.validate(new Remote("DE111111111", null))).isEmpty();
            assertThatThrownBy(() -> validator.validate(new Remote("DE999999999", null)))
                .isInstanceOf(ValidationException.class).hasStackTraceContaining("temporarily unavailable");
            assertThat(validator.validate(new Remote(null, "GB111111111111"))).isEmpty();
            assertThat(ctx.getBean(RegistryChecks.class).eori("NL999999999")).isEqualTo(RegistryChecks.Status.UNAVAILABLE);
            mock.verify();
        });
    }
}
