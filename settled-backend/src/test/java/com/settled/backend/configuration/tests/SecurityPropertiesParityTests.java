package com.settled.backend.configuration.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.ClassPathResource;

public class SecurityPropertiesParityTests {

    private static final String PREFIX = "spring.security.oauth2.resourceserver.jwt.";
    private static final String ISSUER_URI = PREFIX + "issuer-uri";
    private static final String JWK_SET_URI = PREFIX + "jwk-set-uri";

    @Test
    public void testJwtProperties_baseAndTestHaveSameKeysAndContractValues() throws IOException {
        Map<String, Object> base = jwtProperties("application.yaml");
        Map<String, Object> test = jwtProperties("application-test.yaml");

        assertThat(base).containsKeys(ISSUER_URI, JWK_SET_URI);
        assertThat(base.keySet()).isEqualTo(test.keySet());

        base.remove(ISSUER_URI);
        base.remove(JWK_SET_URI);
        test.remove(ISSUER_URI);
        test.remove(JWK_SET_URI);

        assertThat(base).isNotEmpty().isEqualTo(test);
    }

    private Map<String, Object> jwtProperties(String file) throws IOException {
        EnumerablePropertySource<?> source = (EnumerablePropertySource<?>) new YamlPropertySourceLoader()
                .load(file, new ClassPathResource(file))
                .get(0);
        return Arrays.stream(source.getPropertyNames())
                .filter(name -> name.startsWith(PREFIX))
                .collect(Collectors.toMap(name -> name, source::getProperty));
    }
}
