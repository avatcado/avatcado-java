package example

import com.avatcado.spring.AvatcadoClientCustomizer
import com.avatcado.spring.EoriNumber
import com.avatcado.spring.RegistryChecks
import com.avatcado.spring.VatNumber
import com.avatcado.testing.AvatcadoMock
import jakarta.validation.Validator
import org.springframework.boot.CommandLineRunner
import org.springframework.boot.SpringApplication
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.context.annotation.Bean

data class Customer(@field:VatNumber val vat: String, @field:EoriNumber val eori: String)

@SpringBootConfiguration(proxyBeanMethods = false)
@EnableAutoConfiguration
class Application {
    @Bean
    fun fixtures(): AvatcadoMock = AvatcadoMock()
        .eori("GB111111111111").valid()
        .eori("NL999999999").unavailable()

    @Bean
    fun useOfflineTransport(fixtures: AvatcadoMock) = AvatcadoClientCustomizer { it.transport(fixtures) }

    @Bean
    fun checkout(validator: Validator, registry: RegistryChecks, fixtures: AvatcadoMock) = CommandLineRunner {
        val customer = Customer("DE111111111", "GB111111111111")
        check(validator.validate(customer).isEmpty())
        check(fixtures.callCount() == 0)
        check(registry.eori(customer.eori) == RegistryChecks.Status.SIMULATED_REGISTERED)
        check(registry.eori("NL999999999") == RegistryChecks.Status.UNAVAILABLE)
        fixtures.verify()
        println("Kotlin checkout recognized the simulated result and deferred the outage")
    }
}

fun main(args: Array<String>) {
    SpringApplication.run(Application::class.java, *args).close()
}
