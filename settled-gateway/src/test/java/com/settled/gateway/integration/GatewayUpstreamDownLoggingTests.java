package com.settled.gateway.integration;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.gateway.configuration.LedgerRouteConfiguration;
import com.settled.gateway.configuration.LogCaptor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class GatewayUpstreamDownLoggingTests {

    @Autowired
    private RestTestClient client;

    private LogCaptor logs;

    @DynamicPropertySource
    static void closedLedgerPort(DynamicPropertyRegistry registry) {
        int port = freePort();
        registry.add("settled.gateway.ledger-url", () -> "http://localhost:" + port);
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void captureLogs() {
        logs = LogCaptor.of(LedgerRouteConfiguration.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void shouldLogOnlyErrorCodeAtWarnWhenLedgerIsUnreachable() {
        client.get()
                .uri("/api/v1/accounts")
                .header("X-Request-ID", "down-log-1")
                .exchange()
                .expectStatus()
                .isEqualTo(503);

        ILoggingEvent warn = logs.eventAt(Level.WARN);
        assertThat(warn.getFormattedMessage()).isEqualTo("Ledger call failed");
        assertThat(LogCaptor.keyValues(warn)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(warn).get("errorCode")).isEqualTo("GW_001");
        assertThat(warn.getThrowableProxy()).isNull();
        assertThat(warn.getMDCPropertyMap()).containsEntry("requestId", "down-log-1");
    }

    @Test
    void shouldLogPathAndCauseAtDebugOnly() {
        client.get().uri("/api/v1/accounts").exchange().expectStatus().isEqualTo(503);

        ILoggingEvent debug = logs.eventAt(Level.DEBUG);
        assertThat(LogCaptor.keyValues(debug).get("path")).isEqualTo("/api/v1/accounts");
        assertThat(debug.getThrowableProxy()).isNotNull();
    }
}
