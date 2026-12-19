package com.avatcado.spring;

import com.avatcado.*;
import java.util.function.Supplier;

/** Explicit blocking registry checks. Enable with avatcado.remote-validation-enabled. */
public final class RegistryChecks {
    /** Outcomes for a form that cannot classify an outage as bad input. */
    public enum Status {
        /** Fresh positive answer. */
        REGISTERED,
        /** Fresh negative answer. */
        UNREGISTERED,
        /** Invalid syntax, with no check required. */
        MALFORMED,
        /** A temporary outage or rate limit prevented a check. */
        UNAVAILABLE,
        /** Test-mode positive answer. Never use as registration evidence. */
        SIMULATED_REGISTERED,
        /** Test-mode negative answer. Never reject a customer on this basis. */
        SIMULATED_UNREGISTERED,
        /** The response could not establish the requested registration. */
        REVIEW_REQUIRED
    }

    private final AvatcadoClient client;

    /** Uses an injected client, including offline clients for tests. */
    public RegistryChecks(AvatcadoClient client) { this.client = client; }

    /** Checks VAT syntax locally before requesting a fresh answer without fallback. */
    public Status vat(String number) {
        if (!NumberFormats.vat(number)) return Status.MALFORMED;
        return request(() -> {
            var result = client.vat().validate(number, VatOptions.builder().cache(false).fallback(false).build());
            var data = result.data();
            var meta = result.meta();
            String expected = NumberFormats.normalizeVat(number);
            String country = expected.substring(0, 2);
            // Liechtenstein uses a Swiss UID. BFS can report LI for a CH-prefixed number.
            boolean shared = country.equals("CH") && data.countryCode().equals("LI");
            if (!expected.equals(data.vatNumber()) || !(country.equals(data.countryCode()) || shared))
                return Status.REVIEW_REQUIRED;
            String primary = switch (country) {
                case "GB" -> "hmrc";
                case "CH" -> "bfs";
                case "NO" -> "brreg";
                case "AU" -> "abr";
                default -> "vies";
            };
            return verdict(data.valid(), primary, meta.mode(), meta.source(), meta.sourceStatus(),
                meta.cached() || meta.stale() || meta.cachedAt() != null);
        });
    }

    /** Checks EORI syntax locally before requesting a fresh registry answer. */
    public Status eori(String number) {
        if (!NumberFormats.eori(number)) return Status.MALFORMED;
        return request(() -> {
            var result = client.eori().validate(number, new EoriOptions(false));
            var data = result.data();
            var meta = result.meta();
            String expected = NumberFormats.normalizeEori(number);
            String country = expected.substring(0, 2);
            if (!expected.equals(data.eoriNumber()) || !country.equals(data.countryCode()))
                return Status.REVIEW_REQUIRED;
            String primary = country.equals("GB") ? "hmrc" : "ec_eos";
            return verdict(data.valid(), primary, meta.mode(), meta.source(), meta.sourceStatus(),
                meta.cached() || meta.stale() || meta.cachedAt() != null);
        });
    }

    private Status verdict(boolean valid, String primary, String mode, String source, SourceStatus status,
                           boolean stored) {
        if (status == SourceStatus.UNAVAILABLE || status == SourceStatus.DEGRADED) return Status.UNAVAILABLE;
        if (stored || status != SourceStatus.LIVE) return Status.REVIEW_REQUIRED;
        if ("test".equals(mode) && "test".equals(source))
            return valid ? Status.SIMULATED_REGISTERED : Status.SIMULATED_UNREGISTERED;
        if (!client.hasLiveKeyPrefix() || mode != null || !primary.equals(source)) return Status.REVIEW_REQUIRED;
        return valid ? Status.REGISTERED : Status.UNREGISTERED;
    }

    private static Status request(Supplier<Status> call) {
        try {
            return call.get();
        } catch (RateLimitException | ConnectionException failure) {
            return Status.UNAVAILABLE;
        } catch (InvalidRequestException failure) {
            if (failure.code().equals("invalid_vat_format") || failure.code().equals("invalid_eori_format"))
                return Status.MALFORMED;
            throw failure;
        } catch (AvatcadoException failure) {
            if (failure.status() >= 500) return Status.UNAVAILABLE;
            if (failure instanceof InvalidResponseException) return Status.REVIEW_REQUIRED;
            throw failure;
        }
    }
}
