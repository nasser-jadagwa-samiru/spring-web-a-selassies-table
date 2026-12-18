package com.selassies.table.dto;

import com.selassies.table.model.ReservationAction;

import java.time.Instant;

public record ReservationEventResponse(ReservationAction action, Instant at, String via,
                                       ReservationStateResponse before,
                                       ReservationStateResponse after) {
}
