package com.settled.backend.exceptions;

import com.settled.backend.enums.ErrorCode;

public class InvalidParameterException extends SettledException {
    public InvalidParameterException(String details, String field) {
        super(ErrorCode.INVALID_PARAMETER, details, field);
    }
}
