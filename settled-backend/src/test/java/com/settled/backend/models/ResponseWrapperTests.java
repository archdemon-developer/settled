package com.settled.backend.models;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class ResponseWrapperTests {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void shouldUseRequestIdFromMdcOnSuccess() {
        MDC.put("requestId", "req-from-mdc");

        assertEquals("req-from-mdc", ResponseWrapper.success(200, "data").getRequestId());
    }

    @Test
    void shouldUseRequestIdFromMdcOnError() {
        MDC.put("requestId", "req-from-mdc");
        ErrorDetails error =
                ErrorDetails.builder().errorCode("TEST_001").message("boom").build();

        assertEquals("req-from-mdc", ResponseWrapper.error(400, error).getRequestId());
    }

    @Test
    void shouldGenerateRequestIdWhenMdcIsEmpty() {
        String requestId = ResponseWrapper.success(200, "data").getRequestId();

        assertNotNull(UUID.fromString(requestId));
    }
}
