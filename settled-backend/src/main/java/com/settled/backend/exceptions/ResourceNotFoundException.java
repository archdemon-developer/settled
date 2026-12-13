package com.settled.backend.exceptions;

import com.settled.backend.enums.ErrorCode;

public class ResourceNotFoundException extends SettledException {
    public ResourceNotFoundException(ErrorCode errorCode, String details) {
        super(errorCode, details);
    }

    public ResourceNotFoundException(ErrorCode errorCode, String details, String field) {
        super(errorCode, details, field);
    }
}
