package com.settled.gateway.integration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
public class GatewayUpstreamDownTests {

    @Autowired
    private RestTestClient client;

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

    @Test
    public void testGet_whenUpstreamIsDown_returnsServiceUnavailableEnvelope() {
        client.get()
                .uri("/api/v1/accounts")
                .header("X-Request-ID", "down-1")
                .exchange()
                .expectStatus()
                .isEqualTo(503)
                .expectHeader()
                .valueEquals("X-Request-ID", "down-1")
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ERROR")
                .jsonPath("$.code")
                .isEqualTo(503)
                .jsonPath("$.requestId")
                .isEqualTo("down-1")
                .jsonPath("$.error.errorCode")
                .isEqualTo("GW_001");
    }
}
