package com.settled.gateway.configuration.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

class BaseConfigurationTests {

    private final PropertySource<?> base = load();

    @Test
    void noProfileIsActiveByDefault() {
        assertThat(base.getProperty("spring.profiles.active")).isNull();
    }

    @Test
    void baseConfigurationDefinesUpstreamTimeouts() {
        assertThat(base.getProperty("spring.http.clients.connect-timeout")).isEqualTo("2s");
        assertThat(base.getProperty("spring.http.clients.read-timeout")).isEqualTo("10s");
    }

    @Test
    void baseConfigurationTakesLedgerUrlFromEnvironment() {
        assertThat(base.getProperty("settled.gateway.ledger-url")).isEqualTo("${LEDGER_URL}");
    }

    private static PropertySource<?> load() {
        try {
            return new YamlPropertySourceLoader()
                    .load("base", new ClassPathResource("application.yaml"))
                    .getFirst();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
