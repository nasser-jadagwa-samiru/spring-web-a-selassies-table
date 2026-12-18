package com.selassies.table.exception;

// A late retry on the old endpoint whose reservation was cancelled since. That response has no
// status field, so a 200 would read as a live booking; 410 says it existed and is gone.
public class ReservationCancelledException extends BookingRefusedException {

    public ReservationCancelledException(Long reservationId) {
        super(ErrorCode.RESERVATION_CANCELLED, "Reservation " + reservationId
                + " was made with this Idempotency-Key and has since been cancelled");
    }
}
