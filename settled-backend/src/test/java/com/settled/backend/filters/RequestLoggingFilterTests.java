package com.settled.backend.filters;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.backend.configuration.LogCaptor;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

class RequestLoggingFilterTests {

    private final RequestLoggingFilter filter = new RequestLoggingFilter();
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
    void shouldLogMethodRouteStatusAndDurationAtInfo() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts/abc");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/accounts/{id}");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        ILoggingEvent event = logs.eventAt(Level.INFO);
        Map<String, Object> fields = LogCaptor.keyValues(event);
        assertThat(event.getFormattedMessage()).isEqualTo("Request completed");
        assertThat(fields.get("method")).isEqualTo("GET");
        assertThat(fields.get("route")).isEqualTo("/api/v1/accounts/{id}");
        assertThat(fields.get("status")).isEqualTo(200);
        assertThat(fields.get("durationMs")).isNotNull();
    }

    @Test
    void shouldLogUnmatchedWhenNoRouteWasResolved() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(401));

        Map<String, Object> fields = LogCaptor.keyValues(logs.eventAt(Level.INFO));
        assertThat(fields.get("route")).isEqualTo("unmatched");
        assertThat(fields.get("status")).isEqualTo(401);
    }

    @Test
    void shouldNotLogRawPathOrQueryAtInfo() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts/abc");
        request.setQueryString("code=SAV");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        ILoggingEvent event = logs.eventAt(Level.INFO);
        assertThat(LogCaptor.keyValues(event)).doesNotContainKeys("path", "query");
        assertThat(event.getFormattedMessage()).doesNotContain("abc").doesNotContain("SAV");
    }

    @Test
    void shouldLogRawPathAndQueryAtDebugOnly() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.setQueryString("code=SAV");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        Map<String, Object> fields = LogCaptor.keyValues(logs.eventAt(Level.DEBUG));
        assertThat(fields.get("path")).isEqualTo("/api/v1/accounts");
        assertThat(fields.get("query")).isEqualTo("code=SAV");
    }

    @Test
    void shouldNeverLogTheAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.addHeader("Authorization", "Bearer secret-token-value");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(logs.events()).isNotEmpty();
        logs.events().forEach(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("secret-token-value");
            assertThat(LogCaptor.keyValues(event).values().toString()).doesNotContain("secret-token-value");
        });
    }

    @Test
    void shouldSkipHealthChecks() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(logs.events()).isEmpty();
    }
}
