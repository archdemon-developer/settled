package com.settled.gateway.errors;

import java.time.Instant;

public record GatewayError(String status, int code, Instant timestamp, String requestId, ErrorDetail error) {

    public record ErrorDetail(String errorCode, String message) {}

    public static GatewayError of(GatewayErrorCode errorCode, String requestId) {
        return new GatewayError(
                "ERROR",
                errorCode.status().value(),
                Instant.now(),
                requestId,
                new ErrorDetail(errorCode.code(), errorCode.message()));
    }
}
