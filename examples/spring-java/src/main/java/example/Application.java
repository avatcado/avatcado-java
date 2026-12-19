package example;

import com.avatcado.spring.*;
import com.avatcado.testing.AvatcadoMock;
import jakarta.validation.Validator;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;

@SpringBootConfiguration(proxyBeanMethods = false)
@EnableAutoConfiguration
public class Application {
    record Customer(@VatNumber String vat, @EoriNumber String eori) {}

    @Bean AvatcadoMock fixtures() {
        return new AvatcadoMock().vat("DE111111111").valid().vat("DE999999999").unavailable();
    }

    @Bean AvatcadoClientCustomizer useOfflineTransport(AvatcadoMock fixtures) {
        return builder -> builder.transport(fixtures);
    }

    @Bean CommandLineRunner checkout(Validator validator, RegistryChecks registry, AvatcadoMock fixtures) {
        return args -> {
            var customer = new Customer("DE111111111", "GB111111111111");
            if (!validator.validate(customer).isEmpty() || fixtures.callCount() != 0)
                throw new AssertionError("Local validation failed");
            if (registry.vat(customer.vat()) != RegistryChecks.Status.SIMULATED_REGISTERED)
                throw new AssertionError("Expected a simulated registration");
            if (registry.vat("DE999999999") != RegistryChecks.Status.UNAVAILABLE)
                throw new AssertionError("A registry outage needs another check");
            fixtures.verify();
            System.out.println("Java checkout recognized the simulated result and deferred the outage");
        };
    }

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args).close();
    }
}
