package com.settled.backend.filters;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTests {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void shouldHonourValidInboundRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "client-req-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInChain = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> seenInChain.set(MDC.get(RequestIdFilter.MDC_KEY)));

        assertThat(response.getHeader(RequestIdFilter.REQUEST_ID_HEADER)).isEqualTo("client-req-123");
        assertThat(seenInChain.get()).isEqualTo("client-req-123");
    }

    @Test
    void shouldGenerateUuidWhenHeaderIsMissing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {});

        String generated = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(UUID.fromString(generated)).isNotNull();
    }

    @Test
    void shouldReplaceInvalidInboundRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "bad id\nwith newline");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        String replaced = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(replaced).isNotEqualTo("bad id\nwith newline");
        assertThat(UUID.fromString(replaced)).isNotNull();
    }

    @Test
    void shouldReplaceInboundRequestIdLongerThan64Characters() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "a".repeat(65));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(UUID.fromString(response.getHeader(RequestIdFilter.REQUEST_ID_HEADER)))
                .isNotNull();
    }

    @Test
    void shouldClearMdcAfterRequest() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {});

        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void shouldClearMdcEvenWhenChainThrows() {
        try {
            filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
                throw new IllegalStateException("boom");
            });
        } catch (Exception ignored) {
        }

        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }
}
