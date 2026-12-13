package com.settled.backend.integration;

import com.settled.backend.configuration.JwtTestConfiguration;
import com.settled.backend.configuration.PostgresContainerTestConfiguration;
import com.settled.backend.configuration.TestJwtIssuer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import({PostgresContainerTestConfiguration.class, JwtTestConfiguration.class})
public class SecurityIntegrationTests {

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestJwtIssuer issuer;

    @Test
    public void testListAccounts_withoutToken_returnsUnauthorized() {
        assertUnauthorizedEnvelope(client.get().uri("/api/v1/accounts").exchange());
    }

    @Test
    public void testListAccounts_withValidToken_returnsOk() {
        String token = issuer.token("settled-api", Instant.now().plusSeconds(300), List.of("LEDGER_READ"));

        client.get()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .doesNotExist("Set-Cookie");
    }

    @Test
    public void testListAccounts_withWrongAudience_returnsUnauthorized() {
        String token = issuer.token("account", Instant.now().plusSeconds(300), List.of("LEDGER_READ"));

        assertListAccountsRejected(token);
    }

    @Test
    public void testListAccounts_withExpiredToken_returnsUnauthorized() {
        String token = issuer.token("settled-api", Instant.now().minusSeconds(300), List.of("LEDGER_READ"));

        assertListAccountsRejected(token);
    }

    @Test
    public void testListAccounts_withTokenSignedByUnknownKey_returnsUnauthorized() {
        String token = new TestJwtIssuer().token("settled-api", Instant.now().plusSeconds(300), List.of("LEDGER_READ"));

        assertListAccountsRejected(token);
    }

    @Test
    public void testListAccounts_withOnlyKeycloakRoles_returnsForbidden() {
        String token = issuer.token(
                "settled-api",
                Instant.now().plusSeconds(300),
                List.of("default-roles-settled", "offline_access", "uma_authorization"));

        assertForbiddenEnvelope(client.get()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange());
    }

    @Test
    public void testListAccounts_withWriteRoleOnly_returnsForbidden() {
        String token = issuer.token("settled-api", Instant.now().plusSeconds(300), List.of("LEDGER_WRITE"));

        assertForbiddenEnvelope(client.get()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange());
    }

    @Test
    public void testCreateAccount_withReadRoleOnly_returnsForbidden() {
        String token = issuer.token("settled-api", Instant.now().plusSeconds(300), List.of("LEDGER_READ"));

        assertForbiddenEnvelope(client.post()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "ACC001", "name", "Cash", "type", "SAVINGS"))
                .exchange());
    }

    private void assertForbiddenEnvelope(RestTestClient.ResponseSpec response) {
        response.expectStatus()
                .isForbidden()
                .expectHeader()
                .doesNotExist("Set-Cookie")
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ERROR")
                .jsonPath("$.code")
                .isEqualTo(403)
                .jsonPath("$.error.errorCode")
                .isEqualTo("AUTH_002")
                .jsonPath("$.requestId")
                .isNotEmpty();
    }

    private void assertListAccountsRejected(String token) {
        RestTestClient.ResponseSpec response = client.get()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange();

        assertUnauthorizedEnvelope(response);
        response.expectHeader().valueMatches("WWW-Authenticate", ".*invalid_token.*");
    }

    private void assertUnauthorizedEnvelope(RestTestClient.ResponseSpec response) {
        response.expectStatus()
                .isUnauthorized()
                .expectHeader()
                .exists("WWW-Authenticate")
                .expectHeader()
                .doesNotExist("Set-Cookie")
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectHeader()
                .valueMatches("Content-Type", ".*charset=UTF-8.*")
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ERROR")
                .jsonPath("$.code")
                .isEqualTo(401)
                .jsonPath("$.error.errorCode")
                .isEqualTo("AUTH_001")
                .jsonPath("$.requestId")
                .isNotEmpty();
    }
}
