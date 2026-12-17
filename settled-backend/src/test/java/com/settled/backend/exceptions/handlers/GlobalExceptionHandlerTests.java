package com.settled.backend.exceptions.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.backend.configuration.LogCaptor;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.exceptions.ResourceNotFoundException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class GlobalExceptionHandlerLoggingTests {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private LogCaptor logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCaptor.of(GlobalExceptionHandler.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void shouldLogOnlyErrorCodeAtInfoForSettledException() {
        handler.handleSettledException(
                new ResourceNotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, "Account with ID abc-123 not found"));

        ILoggingEvent info = logs.eventAt(Level.INFO);
        assertThat(info.getFormattedMessage()).isEqualTo("Request rejected");
        assertThat(LogCaptor.keyValues(info)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(info).get("errorCode")).isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND.getCode());
        assertThat(LogCaptor.keyValues(logs.eventAt(Level.DEBUG)).get("details"))
                .isEqualTo("Account with ID abc-123 not found");
    }

    @Test
    void shouldLogFieldNamesButNeverRejectedValuesForValidationFailure() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError first =
                new FieldError("createRequest", "code", "secret-value", false, null, null, "must not be blank");
        FieldError second = new FieldError("createRequest", "name", "must not be blank");
        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(first, second));

        handler.handleValidationException(ex);

        ILoggingEvent info = logs.eventAt(Level.INFO);
        assertThat(LogCaptor.keyValues(info)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(info).get("errorCode")).isEqualTo(ErrorCode.VALIDATION_ERROR.getCode());
        assertThat(LogCaptor.keyValues(logs.eventAt(Level.DEBUG)).get("fields")).isEqualTo("code,name");
        assertThat(everythingLogged()).doesNotContain("secret-value");
    }

    @Test
    void shouldLogOnlyCauseTypeForUnreadableBody() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "secret-fragment",
                new RuntimeException("inner secret-fragment"),
                new MockHttpInputMessage(new byte[0]));

        handler.handleUnreadableBody(ex);

        ILoggingEvent info = logs.eventAt(Level.INFO);
        assertThat(LogCaptor.keyValues(info)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(info).get("errorCode")).isEqualTo(ErrorCode.MALFORMED_REQUEST.getCode());
        assertThat(LogCaptor.keyValues(logs.eventAt(Level.DEBUG)).get("cause")).isEqualTo("RuntimeException");
        assertThat(everythingLogged()).doesNotContain("secret-fragment");
    }

    @Test
    void shouldKeepClientValueOutOfInfoForTypeMismatch() {
        MethodArgumentTypeMismatchException ex = mock(MethodArgumentTypeMismatchException.class);
        when(ex.getName()).thenReturn("id");
        when(ex.getMessage()).thenReturn("Failed to convert 'not-a-uuid'");

        handler.handleTypeMismatch(ex);

        ILoggingEvent info = logs.eventAt(Level.INFO);
        assertThat(LogCaptor.keyValues(info)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(info).get("errorCode")).isEqualTo(ErrorCode.INVALID_PARAMETER.getCode());
        assertThat(info.getFormattedMessage()).doesNotContain("not-a-uuid");
        ILoggingEvent debug = logs.eventAt(Level.DEBUG);
        assertThat(LogCaptor.keyValues(debug).get("parameter")).isEqualTo("id");
        assertThat(LogCaptor.keyValues(debug).get("reason")).isEqualTo("Failed to convert 'not-a-uuid'");
    }

    @Test
    void shouldLogAccessDeniedAsWarnWithoutTheExceptionMessage() {
        handler.handleAccessDeniedException(new AccessDeniedException("secret-detail"));

        ILoggingEvent warn = logs.eventAt(Level.WARN);
        assertThat(warn.getFormattedMessage()).isEqualTo("Request rejected");
        assertThat(LogCaptor.keyValues(warn)).containsOnlyKeys("errorCode");
        assertThat(LogCaptor.keyValues(warn).get("errorCode")).isEqualTo(ErrorCode.FORBIDDEN.getCode());
        assertThat(everythingLogged()).doesNotContain("secret-detail");
    }

    @Test
    void shouldLogUnexpectedErrorAtErrorWithStackTrace() {
        handler.handleGenericException(new RuntimeException("boom"));

        ILoggingEvent error = logs.eventAt(Level.ERROR);
        assertThat(error.getFormattedMessage()).isEqualTo("Unexpected error");
        assertThat(LogCaptor.keyValues(error).get("errorCode")).isEqualTo("INTERNAL_ERROR");
        assertThat(error.getThrowableProxy()).isNotNull();
    }

    private String everythingLogged() {
        StringBuilder text = new StringBuilder();
        logs.events().forEach(event -> {
            text.append(event.getFormattedMessage());
            text.append(LogCaptor.keyValues(event).values());
        });
        return text.toString();
    }
}
