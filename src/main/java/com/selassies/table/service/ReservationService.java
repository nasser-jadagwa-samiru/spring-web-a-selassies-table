package com.selassies.table.service;

import com.selassies.table.dto.BookingRequestResponse;
import com.selassies.table.dto.BookingRequestResult;
import com.selassies.table.dto.ReservationEventResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReservationResult;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.ReservationCancelledException;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationStatus;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

// Serves the existing reservation endpoints. Reads are answered here; every write is passed to
// BookingService, so the old endpoints follow the same booking rules as the new one.
@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final BookingService booking;
    private final ReservationHistoryService reservationHistory;
    private final BookingRequestService bookingRequests;

    public ReservationService(ReservationRepository reservations, BookingService booking,
                              ReservationHistoryService reservationHistory,
                              BookingRequestService bookingRequests) {
        this.reservations = reservations;
        this.booking = booking;
        this.reservationHistory = reservationHistory;
        this.bookingRequests = bookingRequests;
    }

    public List<ReservationResponse> list(LocalDate date) {
        List<Reservation> found = date == null ? reservations.findAll() : reservations.findByDate(date);
        return found.stream()
                .filter(Predicate.not(Reservation::isCancelled))
                .map(ReservationService::toResponse)
                .toList();
    }

    // A cancelled reservation is kept for its history, but these endpoints treat it as gone.
    public ReservationResponse get(Long id) {
        return reservations.findConfirmedById(id)
                .map(ReservationService::toResponse)
                .orElseThrow(() -> new NotFoundException("Reservation " + id + " not found"));
    }

    public ReservationResponse create(ReservationRequest request) {
        return toResponse(booking.create(toReservation(null, request), "POST /api/reservations"));
    }

    // With an Idempotency-Key the old endpoint becomes retry-safe through the same key store as
    // booking requests. Its response cannot say "cancelled", so a late retry of a cancelled
    // reservation is refused instead of being shown as a live booking.
    public ReservationResult createOnce(String idempotencyKey, ReservationRequest request) {
        BookingRequestResult result = bookingRequests.submitToReservations(idempotencyKey, request);
        BookingRequestResponse made = result.booking();
        if (made.status() == ReservationStatus.CANCELLED) {
            throw new ReservationCancelledException(made.reservationId());
        }
        return new ReservationResult(toResponse(made), result.replayed());
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        return toResponse(booking.update(toReservation(id, request)));
    }

    public void cancel(Long id) {
        booking.cancel(id);
    }

    // Unlike the other reads, history includes cancelled reservations: that is its purpose.
    public List<ReservationEventResponse> history(Long id) {
        if (reservations.findById(id).isEmpty()) {
            throw new NotFoundException("Reservation " + id + " not found");
        }
        return reservationHistory.findFor(id);
    }

    private static Reservation toReservation(Long id, ReservationRequest request) {
        return new Reservation(id, request.tableId(), request.date(), request.time(),
                request.partySize(), request.guestName(), request.phone());
    }

    private static ReservationResponse toResponse(BookingRequestResponse made) {
        return new ReservationResponse(made.reservationId(), made.tableId(), made.date(),
                made.time(), made.partySize(), made.guestName(), made.phone());
    }

    static ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
    }
}
