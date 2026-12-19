package com.avatcado.spring.testing;

import com.avatcado.AvatcadoClient;
import com.avatcado.testing.AvatcadoMock;
import java.lang.annotation.*;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.*;

/**
 * Adds an offline AvatcadoClient and injectable AvatcadoMock to a Spring test.
 * Expectations reset before each method. Any unused expectations fail that test.
 */
@Documented
@Inherited
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(MockAvatcado.Configuration.class)
@TestExecutionListeners(listeners = MockAvatcado.Lifecycle.class,
    mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
public @interface MockAvatcado {
    /** Test-only beans. The real auto-configured client backs off. */
    @TestConfiguration(proxyBeanMethods = false)
    class Configuration {
        @Bean AvatcadoMock avatcadoMock() { return new AvatcadoMock(); }

        @Bean @Primary
        AvatcadoClient mockAvatcadoClient(AvatcadoMock mock) { return mock.client(); }
    }

    /** Keeps offline scenarios isolated in the cached Spring application context. */
    final class Lifecycle implements TestExecutionListener {
        @Override public void beforeTestMethod(TestContext context) {
            context.getApplicationContext().getBean(AvatcadoMock.class).reset();
        }

        @Override public void afterTestMethod(TestContext context) {
            var mock = context.getApplicationContext().getBean(AvatcadoMock.class);
            try {
                if (context.getTestException() == null) mock.verify();
            } finally {
                mock.reset();
            }
        }
    }
}
