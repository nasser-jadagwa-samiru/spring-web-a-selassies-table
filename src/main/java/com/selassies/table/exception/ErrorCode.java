package com.selassies.table.exception;

public enum ErrorCode {
    IDEMPOTENCY_KEY_MISSING,
    IDEMPOTENCY_KEY_REUSED,
    TABLE_TAKEN,
    PARTY_TOO_LARGE,
    BOOKING_IN_PAST,
    OUTSIDE_OPENING_HOURS
}
