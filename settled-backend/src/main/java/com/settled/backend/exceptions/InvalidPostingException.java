package com.settled.backend.exceptions;

import com.settled.backend.enums.ErrorCode;

public class InvalidPostingException extends SettledException {
    public InvalidPostingException(ErrorCode errorCode, String details) {
        super(errorCode, details);
    }

    public InvalidPostingException(ErrorCode errorCode, String details, String field) {
        super(errorCode, details, field);
    }
}
