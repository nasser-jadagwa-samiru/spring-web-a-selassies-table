package com.selassies.table.exception;

public class BookingRuleViolationException extends BookingRefusedException {

    public BookingRuleViolationException(ErrorCode code, String message) {
        super(code, message);
    }
}
