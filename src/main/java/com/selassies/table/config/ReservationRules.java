package com.selassies.table.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties("reservations")
public record ReservationRules(@NotNull Duration sittingDuration) {
}
