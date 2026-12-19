package example;

import com.avatcado.*;
import com.avatcado.testing.AvatcadoMock;

/** Offline example for canonical German VAT numbers. Defer other inputs to review. */
public final class Checkout {
    enum Decision {
        VERIFIED, UNREGISTERED, SIMULATED_REGISTERED, SIMULATED_UNREGISTERED, CORRECT_FORMAT, RETRY_LATER, REVIEW
    }

    private final AvatcadoClient client;

    public Checkout(AvatcadoClient client) { this.client = client; }

    Decision check(String number) {
        try {
            var fresh = VatOptions.builder().cache(false).fallback(false).build();
            var result = client.vat().validate(number, fresh);
            var meta = result.meta();
            var data = result.data();
            if (!number.matches("DE[0-9]{9}") || !number.equals(data.vatNumber()) || !"DE".equals(data.countryCode())
                    || meta.stale() || meta.cached() || meta.cachedAt() != null || meta.sourceStatus() != SourceStatus.LIVE)
                return Decision.REVIEW;
            if ("test".equals(meta.mode()) && "test".equals(meta.source()))
                return data.valid() ? Decision.SIMULATED_REGISTERED : Decision.SIMULATED_UNREGISTERED;
            if (!client.hasLiveKeyPrefix() || meta.mode() != null || !"vies".equals(meta.source())) return Decision.REVIEW;
            return data.valid() ? Decision.VERIFIED : Decision.UNREGISTERED;
        } catch (InvalidRequestException failure) {
            if ("invalid_vat_format".equals(failure.code())) return Decision.CORRECT_FORMAT;
            throw failure;
        } catch (UnavailableException | ConnectionException | RateLimitException temporary) {
            return Decision.RETRY_LATER;
        } catch (InvalidResponseException malformed) {
            return Decision.REVIEW;
        }
    }

    /** Runs one or all scenarios without connecting to a registry. */
    public static void main(String[] args) {
        if (args.length > 1) throw new IllegalArgumentException("Expected one scenario name");
        String[] cases = args.length == 0 ? new String[] {"valid", "invalid", "malformed", "outage"} : args;
        for (String scenario : cases) {
            var mock = new AvatcadoMock();
            String number = switch (scenario) {
                case "valid" -> { mock.vat("DE111111111").valid(); yield "DE111111111"; }
                case "invalid" -> { mock.vat("DE000000000").invalid(); yield "DE000000000"; }
                case "malformed" -> { mock.vat("DE123").malformed(); yield "DE123"; }
                case "outage" -> { mock.vat("DE999999999").unavailable(); yield "DE999999999"; }
                default -> throw new IllegalArgumentException("Use valid, invalid, malformed or outage");
            };
            var checkout = new Checkout(mock.client());
            System.out.printf("%-12s %s%n", scenario, checkout.check(number));
            mock.verify();
        }
    }
}
