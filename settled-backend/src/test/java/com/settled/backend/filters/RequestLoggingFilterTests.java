package com.settled.backend.filters;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

class RequestLoggingFilterTests {

    private final RequestLoggingFilter filter = new RequestLoggingFilter();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    private ListAppender<ILoggingEvent> appender;
    private Level originalLevel;

    @BeforeEach
    void attachAppender() {
        originalLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
        logger.setLevel(originalLevel);
    }

    @Test
    void shouldLogMethodRouteStatusAndDurationAtInfo() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts/abc");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/accounts/{id}");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        ILoggingEvent event = eventAt(Level.INFO);
        Map<String, Object> fields = keyValues(event);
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

        Map<String, Object> fields = keyValues(eventAt(Level.INFO));
        assertThat(fields.get("route")).isEqualTo("unmatched");
        assertThat(fields.get("status")).isEqualTo(401);
    }

    @Test
    void shouldNotLogRawPathOrQueryAtInfo() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts/abc");
        request.setQueryString("code=SAV");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        ILoggingEvent event = eventAt(Level.INFO);
        assertThat(keyValues(event)).doesNotContainKeys("path", "query");
        assertThat(event.getFormattedMessage()).doesNotContain("abc").doesNotContain("SAV");
    }

    @Test
    void shouldLogRawPathAndQueryAtDebugOnly() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.setQueryString("code=SAV");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        Map<String, Object> fields = keyValues(eventAt(Level.DEBUG));
        assertThat(fields.get("path")).isEqualTo("/api/v1/accounts");
        assertThat(fields.get("query")).isEqualTo("code=SAV");
    }

    @Test
    void shouldNeverLogTheAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.addHeader("Authorization", "Bearer secret-token-value");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(appender.list).isNotEmpty();
        appender.list.forEach(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("secret-token-value");
            assertThat(keyValues(event).values().toString()).doesNotContain("secret-token-value");
        });
    }

    @Test
    void shouldSkipHealthChecks() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(appender.list).isEmpty();
    }

    private ILoggingEvent eventAt(Level level) {
        return appender.list.stream()
                .filter(event -> event.getLevel() == level)
                .findFirst()
                .orElseThrow();
    }

    private static Map<String, Object> keyValues(ILoggingEvent event) {
        return event.getKeyValuePairs().stream().collect(Collectors.toMap(kv -> kv.key, kv -> kv.value));
    }
}
