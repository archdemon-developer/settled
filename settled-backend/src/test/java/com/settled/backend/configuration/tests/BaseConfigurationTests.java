package com.settled.backend.configuration.tests;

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
    void datasourceComesFromEnvironment() {
        assertThat(base.getProperty("spring.datasource.url")).isEqualTo("${POSTGRES_URL}");
        assertThat(base.getProperty("spring.datasource.username")).isEqualTo("${POSTGRES_USERNAME}");
        assertThat(base.getProperty("spring.datasource.password")).isEqualTo("${POSTGRES_PASSWORD}");
    }

    @Test
    void redisComesFromEnvironment() {
        assertThat(base.getProperty("spring.data.redis.host")).isEqualTo("${REDIS_HOST}");
        assertThat(base.getProperty("spring.data.redis.port")).isEqualTo("${REDIS_PORT}");
    }

    @Test
    void tokenIssuerComesFromEnvironment() {
        assertThat(base.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"))
                .isEqualTo("${KEYCLOAK_ISSUER_URI}");
        assertThat(base.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
                .isEqualTo("${KEYCLOAK_JWK_SET_URI}");
    }

    @Test
    void flywayDoesNotBaselineExistingSchemasByDefault() {
        assertThat(base.getProperty("spring.flyway.baseline-on-migrate")).isNull();
    }

    @Test
    void swaggerIsOffByDefault() {
        assertThat(base.getProperty("springdoc.swagger-ui.enabled")).isEqualTo(false);
        assertThat(base.getProperty("springdoc.api-docs.enabled")).isEqualTo(false);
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