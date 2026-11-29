package com.settled.exceptions;

import com.settled.enums.ErrorCode;

public class InvalidParameterException extends SettledException {
    public InvalidParameterException(String details, String field) {
        super(ErrorCode.INVALID_PARAMETER, details, field);
    }
}
