package com.avatcado.spring.testing;

import static org.assertj.core.api.Assertions.*;

import com.avatcado.*;
import com.avatcado.spring.AvatcadoAutoConfiguration;
import com.avatcado.testing.AvatcadoMock;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@MockAvatcado
@SpringJUnitConfig(MockAvatcadoTest.Application.class)
class MockAvatcadoTest {
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(AvatcadoAutoConfiguration.class)
    static class Application {}

    @Autowired AvatcadoClient client;
    @Autowired AvatcadoMock mock;

    @Test void injectsMockClientWithoutKeys() {
        assertThat(mock.callCount()).isZero();
        mock.vat("DE111111111").valid().vat("DE000000000").invalid();
        assertThat(client.vat().validate("DE111111111").data().valid()).isTrue();
        assertThat(client.vat().validate("DE000000000").data().valid()).isFalse();
        assertThat(mock.callCount()).isEqualTo(2);
    }

    @Test void resetsBetweenMethodsAndIncludesFailurePaths() {
        assertThat(mock.callCount()).isZero();
        mock.eori("GB111111111111").unavailable();
        assertThatThrownBy(() -> client.eori().validate("GB111111111111")).isInstanceOf(UnavailableException.class);
    }
}
