package com.selassies.table.model;

import java.time.Duration;
import java.time.Instant;

public record IdempotencyRecord(String key, RequestedBooking request, Long bookingRequestId,
                                Instant createdAt) {

    public boolean isExpiredAt(Instant now, Duration lifetime) {
        return createdAt.plus(lifetime).isBefore(now);
    }
}
