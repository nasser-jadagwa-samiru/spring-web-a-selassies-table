package com.selassies.table.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

// What a diner asked for. Being a record, two requests are equal exactly when every field
// matches, which is how a retry is told apart from a different booking under the same key.
public record RequestedBooking(Long tableId, LocalDate date, LocalTime time, int partySize,
                               String guestName, String phone) {

    public LocalDateTime start() {
        return date.atTime(time);
    }

    public Reservation toReservation() {
        return new Reservation(null, tableId, date, time, partySize, guestName, phone);
    }
}
