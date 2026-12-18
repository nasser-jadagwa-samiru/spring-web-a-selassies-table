package com.selassies.table.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

// Business rules the owner may want to change without a code change.
@Validated
@ConfigurationProperties("reservations")
public record ReservationRules(@NotNull Duration sittingDuration,
        @NotNull LocalTime firstSitting,
        @NotNull LocalTime lastSitting,
        @NotNull Duration idempotencyKeyLifetime) {

    public boolean isWithinOpeningHours(LocalTime start) {
        return !start.isBefore(firstSitting) && !start.isAfter(lastSitting);
    }
}
