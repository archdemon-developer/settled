package com.settled.backend.exceptions;

import com.settled.backend.enums.ErrorCode;

public class DuplicateResourceException extends SettledException {
    public DuplicateResourceException(ErrorCode errorCode, String details) {
        super(errorCode, details);
    }

    public DuplicateResourceException(ErrorCode errorCode, String details, String field) {
        super(errorCode, details, field);
    }
}
