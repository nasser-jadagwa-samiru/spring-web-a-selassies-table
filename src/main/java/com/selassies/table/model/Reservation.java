package com.selassies.table.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public class Reservation {

    private final Long id;
    private final Long tableId;
    private final LocalDate date;
    private final LocalTime time;
    private final int partySize;
    private final String guestName;
    private final String phone;
    private final Instant cancelledAt;

    public Reservation(Long id, Long tableId, LocalDate date, LocalTime time,
            int partySize, String guestName, String phone) {
        this.id = id;
        this.tableId = tableId;
        this.date = date;
        this.time = time;
        this.partySize = partySize;
        this.guestName = guestName;
        this.phone = phone;
        this.cancelledAt = null;
    }

    private Reservation(Reservation source, Long id, Instant cancelledAt) {
        this.id = id;
        this.tableId = source.tableId;
        this.date = source.date;
        this.time = source.time;
        this.partySize = source.partySize;
        this.guestName = source.guestName;
        this.phone = source.phone;
        this.cancelledAt = cancelledAt;
    }

    public Reservation withId(Long newId) {
        return new Reservation(this, newId, cancelledAt);
    }

    // Cancelling keeps the record so a disputed booking can always be reconstructed.
    public Reservation cancel(Instant at) {
        return new Reservation(this, id, at);
    }

    public LocalDateTime start() {
        return date.atTime(time);
    }

    public Sitting sitting(Duration length) {
        return Sitting.startingAt(start(), length);
    }

    public TableSitting tableSitting(Duration length) {
        return new TableSitting(tableId, sitting(length));
    }

    public ReservationStatus getStatus() {
        return cancelledAt == null ? ReservationStatus.CONFIRMED : ReservationStatus.CANCELLED;
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    public Long getId() {
        return id;
    }

    public Long getTableId() {
        return tableId;
    }

    public LocalDate getDate() {
        return date;
    }

    public LocalTime getTime() {
        return time;
    }

    public int getPartySize() {
        return partySize;
    }

    public String getGuestName() {
        return guestName;
    }

    public String getPhone() {
        return phone;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}
