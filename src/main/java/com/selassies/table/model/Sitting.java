package com.selassies.table.model;

import java.time.Duration;
import java.time.LocalDateTime;

// Full date-times, so a late sitting that runs past midnight still overlaps the next day's.
public record Sitting(LocalDateTime start, LocalDateTime end) {

    public static Sitting startingAt(LocalDateTime start, Duration length) {
        return new Sitting(start, start.plus(length));
    }

    public boolean overlaps(Sitting other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }
}
