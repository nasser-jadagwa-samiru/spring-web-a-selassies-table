package com.selassies.table.dto;

import com.selassies.table.model.ReservationStatus;

import java.time.LocalDate;
import java.time.LocalTime;

// The booking fields show the reservation as it is now, so a later update or cancel shows here.
public record BookingRequestResponse(Long id, ReservationStatus status, Long reservationId,
                                     Long tableId, LocalDate date, LocalTime time,
                                     LocalTime endsAt, int partySize, String guestName,
                                     String phone) {
}
