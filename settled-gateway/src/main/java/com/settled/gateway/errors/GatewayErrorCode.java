package com.settled.gateway.errors;

import org.springframework.http.HttpStatus;

public enum GatewayErrorCode {
    LEDGER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "GW_001", "Ledger is unavailable"),
    LEDGER_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "GW_002", "Ledger timeout");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;

    GatewayErrorCode(HttpStatus httpStatus, String code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    public HttpStatus status() {
        return httpStatus;
    }

    public String code() {
        return code;
    }

    public String message() {
        return message;
    }
}
