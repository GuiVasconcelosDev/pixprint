package com.padaria.pixprint;

import com.padaria.pixprint.controller.DevSimulacaoController;
import com.padaria.pixprint.service.MockPixGatewayService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class DevSimulationConfigurationTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(DevSimulationConfiguration.class)
            .withPropertyValues("pix.webhook-secret=test-secret");

    @Test
    void mockComponentsAreUnavailableByDefault() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(DevSimulacaoController.class);
            assertThat(context).doesNotHaveBean(MockPixGatewayService.class);
        });
    }

    @Test
    void mockComponentsRequireDevProfileAndExplicitGatewaySelection() {
        contextRunner
                .withPropertyValues("spring.profiles.active=dev", "pix.gateway=mock")
                .run(context -> {
                    assertThat(context).hasSingleBean(DevSimulacaoController.class);
                    assertThat(context).hasSingleBean(MockPixGatewayService.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({DevSimulacaoController.class, MockPixGatewayService.class})
    static class DevSimulationConfiguration {
    }
}
