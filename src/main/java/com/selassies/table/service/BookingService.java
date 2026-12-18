package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.Sitting;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.format.DateTimeFormatter;

// Every reservation write goes through here, so the booking rules are checked in one place.
@Service
public class BookingService {

    private static final DateTimeFormatter CLOCK_TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final ReservationHistoryService history;
    private final ReservationRules rules;
    private final Clock clock;
    private final ReservationWriteLock writeLock;

    public BookingService(ReservationRepository reservations, DiningTableRepository tables,
                          ReservationHistoryService history, ReservationRules rules, Clock clock,
                          ReservationWriteLock writeLock) {
        this.reservations = reservations;
        this.tables = tables;
        this.history = history;
        this.rules = rules;
        this.clock = clock;
        this.writeLock = writeLock;
    }

    public Reservation create(Reservation candidate, String via) {
        return writeLock.run(() -> {
            checkRules(candidate);
            Reservation saved = reservations.save(candidate);
            history.recordCreated(saved, via);
            return saved;
        });
    }

    public Reservation update(Reservation changed) {
        return writeLock.run(() -> {
            Reservation before = findConfirmed(changed.getId());
            checkRules(changed);
            Reservation saved = reservations.save(changed);
            history.recordUpdated(before, saved);
            return saved;
        });
    }

    public Reservation cancel(Long id) {
        return writeLock.run(() -> {
            Reservation before = findConfirmed(id);
            Reservation cancelled = reservations.save(before.cancel(clock.instant()));
            history.recordCancelled(before, cancelled);
            return cancelled;
        });
    }

    private Reservation findConfirmed(Long id) {
        return reservations.findConfirmedById(id)
                .orElseThrow(() -> new NotFoundException("Reservation " + id + " not found"));
    }

    private void checkRules(Reservation candidate) {
        Long tableId = candidate.getTableId();
        DiningTable table = tables.findById(tableId)
                .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
        requireSeats(table, candidate);
        requireFreeSitting(candidate);
    }

    private void requireSeats(DiningTable table, Reservation candidate) {
        if (candidate.getPartySize() > table.getSeats()) {
            throw new BookingRuleViolationException(ErrorCode.PARTY_TOO_LARGE,
                    "Table %d seats %d, but the party is %d"
                            .formatted(table.getId(), table.getSeats(), candidate.getPartySize()));
        }
    }

    private void requireFreeSitting(Reservation candidate) {
        Sitting wanted = candidate.sitting(rules.sittingDuration());
        reservations.findByTableId(candidate.getTableId()).stream()
                .filter(existing -> !existing.isCancelled())
                .filter(existing -> !existing.getId().equals(candidate.getId()))
                .map(existing -> existing.sitting(rules.sittingDuration()))
                .filter(wanted::overlaps)
                .findFirst()
                .ifPresent(taken -> {
                    throw new TableTakenException("Table %d is booked %s–%s".formatted(
                            candidate.getTableId(), taken.start().format(CLOCK_TIME),
                            taken.end().format(CLOCK_TIME)));
                });
    }
}
