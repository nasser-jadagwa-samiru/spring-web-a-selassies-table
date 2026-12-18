package com.selassies.table.exception;

public abstract class BookingRefusedException extends RuntimeException {

    private final ErrorCode code;

    protected BookingRefusedException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
