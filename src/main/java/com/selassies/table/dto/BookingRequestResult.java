package com.selassies.table.dto;

// replayed is true when the Idempotency-Key was seen before and nothing new was created.
public record BookingRequestResult(BookingRequestResponse booking, boolean replayed) {
}
