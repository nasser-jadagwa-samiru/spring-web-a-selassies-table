package com.selassies.table.model;

import com.selassies.table.exception.IdempotencyKeyMissingException;
import com.selassies.table.exception.IdempotencyKeyTooLongException;

// A booking sent with an Idempotency-Key. A missing, blank or overlong key is refused here,
// before the request waits for the write lock.
public record KeyedBooking(String key, RequestedBooking requested) {

    // Room for a UUID or any reasonable client id, while keeping each stored key small.
    public static final int MAX_KEY_LENGTH = 255;

    public KeyedBooking {
        if (key == null || key.isBlank()) {
            throw new IdempotencyKeyMissingException();
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new IdempotencyKeyTooLongException(MAX_KEY_LENGTH);
        }
    }
}
