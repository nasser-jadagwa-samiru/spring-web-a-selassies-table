package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.model.Sitting;
import com.selassies.table.model.TableSitting;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Optional;

// Answers "is this table free for this sitting?" for both booking and suggesting alternatives.
@Component
public class TableAvailability {

    private final ReservationRepository reservations;
    private final ReservationRules rules;

    public TableAvailability(ReservationRepository reservations, ReservationRules rules) {
        this.reservations = reservations;
        this.rules = rules;
    }

    // ignoredReservationId is the booking being moved, which never clashes with itself.
    public Optional<Sitting> findClash(TableSitting wanted, Long ignoredReservationId) {
        return reservations.findByTableId(wanted.tableId()).stream()
                .filter(existing -> !existing.isCancelled())
                .filter(existing -> !Objects.equals(existing.getId(), ignoredReservationId))
                .map(existing -> existing.sitting(rules.sittingDuration()))
                .filter(wanted.sitting()::overlaps)
                .findFirst();
    }

    public boolean isFree(TableSitting wanted, Long ignoredReservationId) {
        return findClash(wanted, ignoredReservationId).isEmpty();
    }
}
