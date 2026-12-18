package com.selassies.table.exception;

public class IdempotencyKeyTooLongException extends RequestRefusedException {

    public IdempotencyKeyTooLongException(int maxLength) {
        super(ErrorCode.IDEMPOTENCY_KEY_TOO_LONG,
                "The Idempotency-Key header must be at most " + maxLength + " characters");
    }
}
