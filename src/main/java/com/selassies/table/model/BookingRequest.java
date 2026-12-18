package com.selassies.table.model;

import java.time.Instant;

public record BookingRequest(Long id, Long reservationId, Instant createdAt) {

    public BookingRequest withId(Long newId) {
        return new BookingRequest(newId, reservationId, createdAt);
    }
}
