package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.DiningTableRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;

// Every booking rule, in one place. BookingService runs these under the write lock, so the
// answer cannot change between the check and the save.
@Component
public class BookingChecks {

    private static final DateTimeFormatter CLOCK_TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final DiningTableRepository tables;
    private final TableAvailability availability;
    private final AlternativesFinder alternatives;
    private final ReservationRules rules;
    private final Clock clock;

    public BookingChecks(DiningTableRepository tables, TableAvailability availability,
            AlternativesFinder alternatives, ReservationRules rules, Clock clock) {
        this.tables = tables;
        this.availability = availability;
        this.alternatives = alternatives;
        this.rules = rules;
        this.clock = clock;
    }

    // Applies to every reservation write, through either endpoint.
    public void requireTableFor(Reservation candidate) {
        Long tableId = candidate.getTableId();
        DiningTable table = tables.findById(tableId)
                .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
        requireSeats(table, candidate);
        requireFreeSitting(table, candidate);
    }

    // Applies to the booking-requests endpoint only. The old endpoints' tests book fixed dates,
    // so a past-date check there would make them fail once those dates pass.
    // The clock is UTC, which is also the restaurant's local time (Accra).
    public void requireBookableTime(Reservation candidate) {
        if (!candidate.start().isAfter(LocalDateTime.now(clock))) {
            throw new BookingRuleViolationException(ErrorCode.BOOKING_IN_PAST,
                    "A booking must start after now");
        }
        if (!rules.isWithinOpeningHours(candidate.getTime())) {
            throw new BookingRuleViolationException(ErrorCode.OUTSIDE_OPENING_HOURS,
                    "A booking must start between %s and %s"
                            .formatted(rules.firstSitting(), rules.lastSitting()));
        }
    }

    private void requireSeats(DiningTable table, Reservation candidate) {
        if (candidate.getPartySize() > table.getSeats()) {
            throw new BookingRuleViolationException(ErrorCode.PARTY_TOO_LARGE,
                    "Table %d seats %d, but the party is %d"
                            .formatted(table.getId(), table.getSeats(), candidate.getPartySize()));
        }
    }

    private void requireFreeSitting(DiningTable table, Reservation candidate) {
        availability.findClash(candidate.tableSitting(rules.sittingDuration()), candidate.getId())
                .ifPresent(taken -> {
                    throw new TableTakenException("Table %d is booked %s–%s".formatted(
                            table.getId(), taken.start().format(CLOCK_TIME),
                            taken.end().format(CLOCK_TIME)),
                            alternatives.suggestFor(candidate, table));
                });
    }
}
