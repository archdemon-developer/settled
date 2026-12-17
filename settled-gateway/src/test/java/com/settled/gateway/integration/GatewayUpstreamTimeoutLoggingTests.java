package com.settled.gateway.integration;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.gateway.configuration.LedgerRouteConfiguration;
import com.settled.gateway.configuration.LogCaptor;
import com.settled.gateway.configuration.UpstreamStubConfiguration;
import com.settled.gateway.configuration.UpstreamStubConfiguration.UpstreamStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.http.clients.read-timeout=500ms")
@AutoConfigureRestTestClient
@Import(UpstreamStubConfiguration.class)
class GatewayUpstreamTimeoutLoggingTests {

    @Autowired
    private RestTestClient client;

    private LogCaptor logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCaptor.of(LedgerRouteConfiguration.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void shouldLogOnlyErrorCodeAtWarnWhenLedgerTimesOut() {
        client.get()
                .uri(UpstreamStub.SLOW_PATH)
                .header("X-Request-ID", "slow-log-1")
                .exchange()
                .expectStatus()
                .isEqualTo(504);

        ILoggingEvent warn = logs.eventAt(Level.WARN);
        assertThat(warn.getFormattedMessage()).isEqualTo("Ledger call failed");
        assertThat(LogCaptor.keyValues(warn)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(warn).get("errorCode")).isEqualTo("GW_002");
        assertThat(warn.getThrowableProxy()).isNull();
        assertThat(warn.getMDCPropertyMap()).containsEntry("requestId", "slow-log-1");
    }
}
