package com.settled.backend.exceptions.handlers;

import com.settled.backend.enums.ErrorCode;
import com.settled.backend.exceptions.SettledException;
import com.settled.backend.models.ErrorDetails;
import com.settled.backend.models.FieldViolation;
import com.settled.backend.models.ResponseWrapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final String REJECTED = "Request rejected";
    private static final String REJECTION_DETAIL = "Rejection detail";

    @ExceptionHandler(SettledException.class)
    public ResponseEntity<ResponseWrapper<?>> handleSettledException(SettledException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        logRejected(errorCode);
        log.atDebug()
                .addKeyValue("details", Objects.toString(ex.getDetails(), ""))
                .addKeyValue("field", Objects.toString(ex.getField(), ""))
                .log(REJECTION_DETAIL);

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode(errorCode.getCode())
                .message(errorCode.getMessage())
                .details(ex.getDetails())
                .field(ex.getField())
                .build();

        return new ResponseEntity<>(
                ResponseWrapper.error(errorCode.getHttpStatus().value(), errorDetails), errorCode.getHttpStatus());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResponseWrapper<?>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        logRejected(ErrorCode.MALFORMED_REQUEST);
        Throwable cause = ex.getCause();
        log.atDebug()
                .addKeyValue("cause", cause == null ? "none" : cause.getClass().getSimpleName())
                .log(REJECTION_DETAIL);

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode(ErrorCode.MALFORMED_REQUEST.getCode())
                .message(ErrorCode.MALFORMED_REQUEST.getMessage())
                .details("Request body is missing, is not valid JSON, or contains an invalid value")
                .build();

        HttpStatus status = ErrorCode.MALFORMED_REQUEST.getHttpStatus();
        return new ResponseEntity<>(ResponseWrapper.error(status.value(), errorDetails), status);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ResponseWrapper<?>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        logRejected(ErrorCode.INVALID_PARAMETER);
        log.atDebug()
                .addKeyValue("parameter", ex.getName())
                .addKeyValue("reason", Objects.toString(ex.getMessage(), ""))
                .log(REJECTION_DETAIL);

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode(ErrorCode.INVALID_PARAMETER.getCode())
                .message(ErrorCode.INVALID_PARAMETER.getMessage())
                .details(String.format("Parameter '%s' has an invalid value", ex.getName()))
                .field(ex.getName())
                .build();

        HttpStatus status = ErrorCode.INVALID_PARAMETER.getHttpStatus();
        return new ResponseEntity<>(ResponseWrapper.error(status.value(), errorDetails), status);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ResponseWrapper<?>> handleValidationException(MethodArgumentNotValidException ex) {
        List<FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> FieldViolation.builder()
                        .field(error.getField())
                        .message(error.getDefaultMessage())
                        .build())
                .toList();

        logRejected(ErrorCode.VALIDATION_ERROR);
        log.atDebug()
                .addKeyValue(
                        "fields",
                        violations.stream().map(FieldViolation::getField).collect(Collectors.joining(",")))
                .log(REJECTION_DETAIL);

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode(ErrorCode.VALIDATION_ERROR.getCode())
                .message(ErrorCode.VALIDATION_ERROR.getMessage())
                .violations(violations)
                .build();

        HttpStatus status = ErrorCode.VALIDATION_ERROR.getHttpStatus();
        return new ResponseEntity<>(ResponseWrapper.error(status.value(), errorDetails), status);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ResponseWrapper<?>> handleAccessDeniedException(AccessDeniedException ex) {
        log.atWarn().addKeyValue("errorCode", ErrorCode.FORBIDDEN.getCode()).log(REJECTED);

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode(ErrorCode.FORBIDDEN.getCode())
                .message(ErrorCode.FORBIDDEN.getMessage())
                .details("You do not have permission to access this resource")
                .build();

        HttpStatus status = ErrorCode.FORBIDDEN.getHttpStatus();
        return new ResponseEntity<>(ResponseWrapper.error(status.value(), errorDetails), status);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseWrapper<?>> handleGenericException(Exception ex) {
        log.atError().addKeyValue("errorCode", "INTERNAL_ERROR").setCause(ex).log("Unexpected error");

        ErrorDetails errorDetails = ErrorDetails.builder()
                .errorCode("INTERNAL_ERROR")
                .message("An unexpected error occurred")
                .build();

        return new ResponseEntity<>(
                ResponseWrapper.error(HttpStatus.INTERNAL_SERVER_ERROR.value(), errorDetails),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private void logRejected(ErrorCode errorCode) {
        log.atInfo().addKeyValue("errorCode", errorCode.getCode()).log(REJECTED);
    }
}
