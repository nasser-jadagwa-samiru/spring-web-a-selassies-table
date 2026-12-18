package com.selassies.table.service;

import com.selassies.table.dto.ReservationEventResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final ReservationHistoryService reservationHistory;
    private final Clock clock;

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              ReservationHistoryService reservationHistory, Clock clock) {
        this.reservations = reservations;
        this.tables = tables;
        this.reservationHistory = reservationHistory;
        this.clock = clock;
    }

    public List<ReservationResponse> list(LocalDate date) {
        List<Reservation> found = date == null ? reservations.findAll() : reservations.findByDate(date);
        return found.stream()
                .filter(Predicate.not(Reservation::isCancelled))
                .map(ReservationService::toResponse)
                .toList();
    }

    public ReservationResponse get(Long id) { return toResponse(findConfirmed(id)); }

    public ReservationResponse create(ReservationRequest request) {
        requireTable(request.tableId());
        Reservation saved = reservations.save(new Reservation(null, request.tableId(), request.date(),
                request.time(), request.partySize(), request.guestName(), request.phone()));
        reservationHistory.recordCreated(saved, "POST /api/reservations");
        return toResponse(saved);
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        Reservation before = findConfirmed(id);
        requireTable(request.tableId());
        Reservation saved = reservations.save(new Reservation(id, request.tableId(), request.date(),
                request.time(), request.partySize(), request.guestName(), request.phone()));
        reservationHistory.recordUpdated(before, saved);
        return toResponse(saved);
    }

    public void cancel(Long id) {
        Reservation before = findConfirmed(id);
        Reservation cancelled = reservations.save(before.cancel(clock.instant()));
        reservationHistory.recordCancelled(before, cancelled);
    }

    // Unlike the other reads, history includes cancelled reservations: that is its purpose.
    public List<ReservationEventResponse> history(Long id) {
        if (reservations.findById(id).isEmpty()) {
            throw new NotFoundException("Reservation " + id + " not found");
        }
        return reservationHistory.findFor(id);
    }

    // A cancelled reservation is kept for its history, but these endpoints treat it as gone.
    private Reservation findConfirmed(Long id) {
        return reservations.findById(id)
                .filter(Predicate.not(Reservation::isCancelled))
                .orElseThrow(() -> new NotFoundException("Reservation " + id + " not found"));
    }

    private void requireTable(Long tableId) {
        if (!tables.existsById(tableId)) {
            throw new NotFoundException("Table " + tableId + " not found");
        }
    }

    static ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
    }
}
