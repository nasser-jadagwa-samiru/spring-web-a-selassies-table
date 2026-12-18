package com.selassies.table.exception;

public class IdempotencyKeyMissingException extends RequestRefusedException {

    public IdempotencyKeyMissingException() {
        super(ErrorCode.IDEMPOTENCY_KEY_MISSING, "The Idempotency-Key header is missing or "
                + "blank; it is what stops a retried request being booked twice");
    }
}
