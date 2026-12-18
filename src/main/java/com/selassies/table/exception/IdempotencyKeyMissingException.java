package com.selassies.table.exception;

public class IdempotencyKeyMissingException extends BookingRefusedException {

    public IdempotencyKeyMissingException() {
        super(ErrorCode.IDEMPOTENCY_KEY_MISSING, "The Idempotency-Key header is required, "
                + "so a retried request is never booked twice");
    }
}
