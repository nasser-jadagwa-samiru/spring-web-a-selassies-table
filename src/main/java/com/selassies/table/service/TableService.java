package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.dto.TableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableInUseException;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.ReservationRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;

// Table changes take the reservation write lock, so a booking can never land on a table in the
// moment that table is deleted or shrunk. Adding a table takes no lock: a new table cannot
// strand a booking.
@Service
public class TableService {

    private final DiningTableRepository tables;
    private final ReservationRepository reservations;
    private final ReservationRules rules;
    private final ReservationWriteLock writeLock;
    private final Clock clock;

    public TableService(DiningTableRepository tables, ReservationRepository reservations,
            ReservationRules rules, ReservationWriteLock writeLock, Clock clock) {
        this.tables = tables;
        this.reservations = reservations;
        this.rules = rules;
        this.writeLock = writeLock;
        this.clock = clock;
    }

    public List<TableResponse> list() {
        return tables.findAll().stream().map(TableService::toResponse).toList();
    }

    public TableResponse get(Long id) {
        return toResponse(find(id));
    }

    public TableResponse create(TableRequest request) {
        return toResponse(tables.save(
                new DiningTable(null, request.label(), request.seats(), request.area())));
    }

    public TableResponse update(Long id, TableRequest request) {
        return writeLock.call(() -> {
            requireExists(id);
            requireRoomForUpcomingParties(id, request.seats());
            return toResponse(tables.save(
                    new DiningTable(id, request.label(), request.seats(), request.area())));
        });
    }

    public void delete(Long id) {
        writeLock.execute(() -> {
            requireExists(id);
            requireNoUpcomingBookings(id);
            tables.deleteById(id);
        });
    }

    private void requireRoomForUpcomingParties(Long id, int seats) {
        int largestParty = upcomingBookings(id).stream()
                .mapToInt(Reservation::getPartySize)
                .max()
                .orElse(0);
        if (seats < largestParty) {
            throw new TableInUseException(ErrorCode.SEATS_BELOW_BOOKED_PARTY,
                    "Table %d has an upcoming booking for %d, so it cannot seat fewer"
                            .formatted(id, largestParty));
        }
    }

    // Past and cancelled bookings do not block a delete: their history keeps the table id.
    private void requireNoUpcomingBookings(Long id) {
        int upcoming = upcomingBookings(id).size();
        if (upcoming > 0) {
            throw new TableInUseException(ErrorCode.TABLE_HAS_BOOKINGS,
                    "Table %d has %d upcoming booking(s); move or cancel them first"
                            .formatted(id, upcoming));
        }
    }

    private List<Reservation> upcomingBookings(Long tableId) {
        LocalDateTime now = LocalDateTime.now(clock);
        return reservations.findByTableId(tableId).stream()
                .filter(reservation -> !reservation.isCancelled())
                .filter(reservation ->
                        reservation.sitting(rules.sittingDuration()).end().isAfter(now))
                .toList();
    }

    private void requireExists(Long id) {
        if (!tables.existsById(id)) {
            throw new NotFoundException("Table " + id + " not found");
        }
    }

    private DiningTable find(Long id) {
        return tables.findById(id)
                .orElseThrow(() -> new NotFoundException("Table " + id + " not found"));
    }

    static TableResponse toResponse(DiningTable t) {
        return new TableResponse(t.getId(), t.getLabel(), t.getSeats(), t.getArea());
    }
}
