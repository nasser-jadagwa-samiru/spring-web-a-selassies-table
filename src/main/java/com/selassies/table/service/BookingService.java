package com.selassies.table.service;

import com.selassies.table.exception.NotFoundException;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.ReservationRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;

// Every reservation write goes through here, under the one write lock, and is recorded in the
// history.
@Service
public class BookingService {

    private final ReservationRepository reservations;
    private final BookingChecks checks;
    private final ReservationHistoryService history;
    private final ReservationWriteLock writeLock;
    private final Clock clock;

    public BookingService(ReservationRepository reservations, BookingChecks checks,
            ReservationHistoryService history, ReservationWriteLock writeLock, Clock clock) {
        this.reservations = reservations;
        this.checks = checks;
        this.history = history;
        this.writeLock = writeLock;
        this.clock = clock;
    }

    public Reservation create(Reservation candidate, WriteOrigin origin) {
        return writeLock.call(() -> insert(candidate, origin));
    }

    // For the booking-requests endpoint, which also refuses a past or out-of-hours start.
    public Reservation createAtBookableTime(Reservation candidate, WriteOrigin origin) {
        return writeLock.call(() -> {
            checks.requireBookableTime(candidate);
            return insert(candidate, origin);
        });
    }

    public Reservation update(Reservation changed) {
        return writeLock.call(() -> {
            Reservation before = findConfirmed(changed.getId());
            checks.requireTableFor(changed);
            Reservation saved = reservations.save(changed);
            history.recordUpdated(before, saved);
            return saved;
        });
    }

    public void cancel(Long id) {
        writeLock.execute(() -> {
            Reservation before = findConfirmed(id);
            Reservation cancelled = reservations.save(before.cancel(clock.instant()));
            history.recordCancelled(before, cancelled);
        });
    }

    private Reservation insert(Reservation candidate, WriteOrigin origin) {
        checks.requireTableFor(candidate);
        Reservation saved = reservations.save(candidate);
        history.recordCreated(saved, origin);
        return saved;
    }

    private Reservation findConfirmed(Long id) {
        return reservations.findConfirmedById(id)
                .orElseThrow(() -> new NotFoundException("Reservation " + id + " not found"));
    }
}
