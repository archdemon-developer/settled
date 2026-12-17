package com.settled.gateway.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.gateway.configuration.LogCaptor;
import com.settled.gateway.configuration.UpstreamStubConfiguration;
import com.settled.gateway.filters.RequestLoggingFilter;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(UpstreamStubConfiguration.class)
class GatewayRequestLoggingTests {

    @Autowired
    private RestTestClient client;

    private LogCaptor logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCaptor.of(RequestLoggingFilter.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void shouldLogLedgerRouteWithTheSameRequestIdAsTheHeader() {
        client.get()
                .uri("/api/v1/accounts")
                .header("X-Request-ID", "gw-log-1")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals("X-Request-ID", "gw-log-1");

        ILoggingEvent event = awaitCompletedLine();
        Map<String, Object> fields = LogCaptor.keyValues(event);
        assertThat(fields.get("route")).isEqualTo("ledger");
        assertThat(fields.get("status")).isEqualTo(200);
        assertThat(fields.get("method")).isEqualTo("GET");
        assertThat(event.getMDCPropertyMap()).containsEntry("requestId", "gw-log-1");
    }

    @Test
    void shouldLogDocsRouteSeparatelyFromLedgerRoute() {
        client.get().uri("/v3/api-docs").exchange().expectStatus().isOk();

        assertThat(LogCaptor.keyValues(awaitCompletedLine()).get("route")).isEqualTo("ledger-docs");
    }

    @Test
    void shouldLogUnmatchedForUnroutedPaths() {
        client.get().uri("/unknown").exchange().expectStatus().isNotFound();

        Map<String, Object> fields = LogCaptor.keyValues(awaitCompletedLine());
        assertThat(fields.get("route")).isEqualTo("unmatched");
        assertThat(fields.get("status")).isEqualTo(404);
    }

    private ILoggingEvent awaitCompletedLine() {
        await().atMost(5, TimeUnit.SECONDS)
                .until(() -> logs.events().stream().anyMatch(event -> event.getLevel() == Level.INFO));
        return logs.eventAt(Level.INFO);
    }
}
