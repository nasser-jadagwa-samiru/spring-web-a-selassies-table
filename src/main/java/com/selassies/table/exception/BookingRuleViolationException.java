package com.selassies.table.exception;

public class BookingRuleViolationException extends RequestRefusedException {

    public BookingRuleViolationException(ErrorCode code, String message) {
        super(code, message);
    }
}
