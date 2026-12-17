package com.settled.backend.exceptions.handlers;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.backend.configuration.LogCaptor;
import com.settled.backend.enums.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.json.JsonMapper;

class SecurityErrorResponderLoggingTests {

    private final SecurityErrorResponder responder =
            new SecurityErrorResponder(JsonMapper.builder().build());
    private LogCaptor logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCaptor.of(SecurityErrorResponder.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void shouldLogOnlyErrorCodeAtWarn() throws Exception {
        responder.commence(
                new MockHttpServletRequest("GET", "/api/v1/accounts"),
                new MockHttpServletResponse(),
                new BadCredentialsException("Jwt expired at 2026-01-01T00:00:00Z"));

        ILoggingEvent warn = logs.eventAt(Level.WARN);
        assertThat(warn.getFormattedMessage()).isEqualTo("Authentication failed");
        assertThat(LogCaptor.keyValues(warn)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(warn).get("errorCode")).isEqualTo(ErrorCode.UNAUTHENTICATED.getCode());
        assertThat(warn.getFormattedMessage()).doesNotContain("Jwt expired");
    }

    @Test
    void shouldLogTheFailureReasonAtDebugOnly() throws Exception {
        responder.commence(
                new MockHttpServletRequest("GET", "/api/v1/accounts"),
                new MockHttpServletResponse(),
                new BadCredentialsException("Jwt expired at 2026-01-01T00:00:00Z"));

        ILoggingEvent debug = logs.eventAt(Level.DEBUG);
        assertThat(LogCaptor.keyValues(debug).get("reason")).isEqualTo("Jwt expired at 2026-01-01T00:00:00Z");
    }

    @Test
    void shouldNeverLogTheAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.addHeader("Authorization", "Bearer secret-token-value");

        responder.commence(request, new MockHttpServletResponse(), new BadCredentialsException("bad token"));

        assertThat(logs.events()).isNotEmpty();
        logs.events().forEach(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("secret-token-value");
            assertThat(LogCaptor.keyValues(event).values().toString()).doesNotContain("secret-token-value");
        });
    }
}
