package com.selassies.table.model;

import com.selassies.table.exception.IdempotencyKeyMissingException;

// A booking sent with an Idempotency-Key. A missing or blank key is refused here, before the
// request waits for the write lock.
public record KeyedBooking(String key, RequestedBooking requested) {

    public KeyedBooking {
        if (key == null || key.isBlank()) {
            throw new IdempotencyKeyMissingException();
        }
    }
}
