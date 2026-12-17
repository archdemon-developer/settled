package com.settled.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.settled.backend.configuration.JwtTestConfiguration;
import com.settled.backend.configuration.LogCaptor;
import com.settled.backend.configuration.PostgresContainerTestConfiguration;
import com.settled.backend.configuration.TestJwtIssuer;
import com.settled.backend.filters.RequestLoggingFilter;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import({PostgresContainerTestConfiguration.class, JwtTestConfiguration.class})
public class RequestCorrelationIntegrationTests {

    private static final String HEADER = "X-Request-ID";

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestJwtIssuer issuer;

    private LogCaptor logs;

    @BeforeEach
    public void captureLogs() {
        logs = LogCaptor.of(RequestLoggingFilter.class);
    }

    @AfterEach
    public void releaseLogs() {
        logs.close();
    }

    @Test
    public void testAuthenticatedRequest_sameIdInBodyHeaderAndLog() {
        String token = issuer.token("settled-api", Instant.now().plusSeconds(300), List.of("LEDGER_READ"));

        client.get()
                .uri("/api/v1/accounts")
                .header(HEADER, "corr-ok-1")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals(HEADER, "corr-ok-1")
                .expectBody()
                .jsonPath("$.requestId")
                .isEqualTo("corr-ok-1");

        assertCompletedLineLogged("corr-ok-1", 200);
    }

    @Test
    public void testRejectedRequest_sameGeneratedIdInBodyHeaderAndLog() {
        List<String> ids = new ArrayList<>();

        RestTestClient.ResponseSpec response =
                client.get().uri("/api/v1/accounts").exchange();
        response.expectStatus().isUnauthorized().expectHeader().value(HEADER, ids::add);
        response.expectBody().jsonPath("$.requestId").isEqualTo(ids.get(0));

        assertThat(UUID.fromString(ids.get(0))).isNotNull();
        assertCompletedLineLogged(ids.get(0), 401);
    }

    @Test
    public void testSequentialRequests_getDistinctIdsAndTheirOwnLogLines() {
        List<String> ids = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            client.get().uri("/api/v1/accounts").exchange().expectHeader().value(HEADER, ids::add);
        }

        assertThat(ids).hasSize(5).doesNotHaveDuplicates();
        ids.forEach(id -> assertCompletedLineLogged(id, 401));
    }

    private void assertCompletedLineLogged(String requestId, int status) {
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(logs.events()).anySatisfy(event -> {
                    assertThat(event.getFormattedMessage()).isEqualTo("Request completed");
                    assertThat(event.getMDCPropertyMap()).containsEntry("requestId", requestId);
                    assertThat(event.getKeyValuePairs()).anySatisfy(pair -> {
                        assertThat(pair.key).isEqualTo("status");
                        assertThat(pair.value).isEqualTo(status);
                    });
                }));
    }
}
