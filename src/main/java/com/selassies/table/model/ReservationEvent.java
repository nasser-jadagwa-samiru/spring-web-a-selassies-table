package com.selassies.table.model;

import java.time.Instant;

// Reservations are immutable, so before and after are exact snapshots of each state.
public record ReservationEvent(Long reservationId, ReservationAction action, Instant at, String via,
                               Reservation before, Reservation after) {
}
