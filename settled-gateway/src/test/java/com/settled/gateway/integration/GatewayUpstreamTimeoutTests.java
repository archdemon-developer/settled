package com.settled.gateway.integration;

import com.settled.gateway.configuration.UpstreamStubConfiguration;
import com.settled.gateway.configuration.UpstreamStubConfiguration.UpstreamStub;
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
public class GatewayUpstreamTimeoutTests {

    @Autowired
    private RestTestClient client;

    @Test
    public void testGet_whenUpstreamIsSlow_returnsGatewayTimeoutEnvelope() {
        client.get()
                .uri(UpstreamStub.SLOW_PATH)
                .header("X-Request-ID", "slow-1")
                .exchange()
                .expectStatus()
                .isEqualTo(504)
                .expectHeader()
                .valueEquals("X-Request-ID", "slow-1")
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo(504)
                .jsonPath("$.requestId")
                .isEqualTo("slow-1")
                .jsonPath("$.error.errorCode")
                .isEqualTo("GW_002");
    }
}
