package com.selassies.table.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The upper bounds are assumptions to confirm with the owner. They stop absurd input, such as a
// table with two billion seats.
public record TableRequest(
        @NotBlank @Size(max = TableRequest.MAX_TEXT_LENGTH) String label,
        @Min(1) @Max(TableRequest.MAX_SEATS) int seats,
        @NotBlank @Size(max = TableRequest.MAX_TEXT_LENGTH) String area) {

    public static final int MAX_SEATS = 20;
    public static final int MAX_TEXT_LENGTH = 50;
}
