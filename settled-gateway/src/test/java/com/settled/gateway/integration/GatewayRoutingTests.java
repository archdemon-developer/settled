package com.settled.gateway.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.settled.gateway.configuration.UpstreamStubConfiguration;
import com.settled.gateway.configuration.UpstreamStubConfiguration.UpstreamStub;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(UpstreamStubConfiguration.class)
public class GatewayRoutingTests {

    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired
    private RestTestClient client;

    @Autowired
    private UpstreamStub upstream;

    @Test
    public void testGet_withAuthorizationAndIdempotencyKey_forwardsThemUnchanged() {
        client.get()
                .uri("/api/v1/accounts")
                .header("Authorization", "Bearer test-token")
                .header("Idempotency-Key", "k-1")
                .exchange()
                .expectStatus()
                .isOk();

        assertThat(upstream.lastHeader("Authorization")).isEqualTo("Bearer test-token");
        assertThat(upstream.lastHeader("Idempotency-Key")).isEqualTo("k-1");
    }

    @Test
    public void testGet_withValidRequestId_forwardsAndEchoesIt() {
        client.get()
                .uri("/api/v1/accounts")
                .header("X-Request-ID", "abc-123")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals("X-Request-ID", "abc-123");

        assertThat(upstream.lastHeaderValues("X-Request-ID")).containsExactly("abc-123");
    }

    @Test
    public void testGet_whenUpstreamReturns401_passesStatusHeaderAndBodyThrough() {
        client.get()
                .uri(UpstreamStub.UNAUTHORIZED_PATH)
                .exchange()
                .expectStatus()
                .isUnauthorized()
                .expectHeader()
                .valueEquals("WWW-Authenticate", UpstreamStub.CHALLENGE)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("AUTH_001");
    }

    @Test
    public void testGet_withInvalidRequestId_replacesItWithGeneratedId() {
        AtomicReference<String> echoed = new AtomicReference<>();

        client.get()
                .uri("/api/v1/accounts")
                .header("X-Request-ID", "bad value!")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .value("X-Request-ID", echoed::set);

        assertThat(echoed.get()).matches(UUID_PATTERN);
        assertThat(upstream.lastHeaderValues("X-Request-ID")).containsExactly(echoed.get());
    }

    @Test
    public void testGet_withoutRequestId_generatesOneAndForwardsIt() {
        AtomicReference<String> echoed = new AtomicReference<>();

        client.get()
                .uri("/api/v1/accounts")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .value("X-Request-ID", echoed::set);

        assertThat(echoed.get()).matches(UUID_PATTERN);
        assertThat(upstream.lastHeaderValues("X-Request-ID")).containsExactly(echoed.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs"})
    public void testGet_swaggerPath_reachesUpstream(String path) {
        client.get()
                .uri(path)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.ok")
                .isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/prometheus", "/actuator/metrics", "/unknown"})
    public void testGet_unroutedPath_returnsNotFound(String path) {
        client.get().uri(path).exchange().expectStatus().isNotFound();
    }

    @Test
    public void testGet_actuatorHealth_returnsUp() {
        client.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("UP");
    }
}
