package com.selassies.table.dto;

import com.selassies.table.validation.SupportedDate;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

// The upper bounds are assumptions to confirm with the owner. They stop absurd input; the party
// size has none of its own because it is always checked against the table's seats.
public record ReservationRequest(
        @NotNull Long tableId,
        @NotNull @SupportedDate LocalDate date,
        @NotNull LocalTime time,
        @Min(1) int partySize,
        @NotBlank @Size(max = ReservationRequest.MAX_NAME_LENGTH) String guestName,
        @NotBlank @Size(max = ReservationRequest.MAX_PHONE_LENGTH) String phone) {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_PHONE_LENGTH = 20;
}
