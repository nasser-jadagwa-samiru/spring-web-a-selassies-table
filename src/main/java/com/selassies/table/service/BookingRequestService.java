package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.dto.BookingRequestResponse;
import com.selassies.table.dto.BookingRequestResult;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.model.BookingRequest;
import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.KeyedBooking;
import com.selassies.table.model.RequestedBooking;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.BookingRequestRepository;
import com.selassies.table.repository.ReservationRepository;
import java.time.Clock;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;

// The retry-safe way to reserve a table. The key lookup and the create run under the same write
// lock as every other reservation write, so a key is never seen as new by two requests at once.
// The old POST /api/reservations uses the same path when it is sent a key, so keys are shared
// and one key means one booking whichever endpoint it reaches.
@Service
public class BookingRequestService {

    private final BookingService booking;
    private final BookingRequestRepository bookingRequests;
    private final IdempotencyKeys keys;
    private final ReservationRepository reservations;
    private final ReservationRules rules;
    private final ReservationWriteLock writeLock;
    private final Clock clock;

    public BookingRequestService(BookingService booking, BookingRequestRepository bookingRequests,
            IdempotencyKeys keys, ReservationRepository reservations, ReservationRules rules,
            ReservationWriteLock writeLock, Clock clock) {
        this.booking = booking;
        this.bookingRequests = bookingRequests;
        this.keys = keys;
        this.reservations = reservations;
        this.rules = rules;
        this.writeLock = writeLock;
        this.clock = clock;
    }

    public BookingRequestResult submit(String idempotencyKey, ReservationRequest request) {
        return submitOnce(new KeyedBooking(idempotencyKey, toRequestedBooking(request)),
                candidate -> booking.createAtBookableTime(candidate,
                        WriteOrigin.BOOKING_REQUEST_POST));
    }

    // For the old endpoint: retry-safe like submit, but with that endpoint's rules, which do not
    // include opening hours or past dates.
    public BookingRequestResult submitToReservations(String idempotencyKey,
            ReservationRequest request) {
        return submitOnce(new KeyedBooking(idempotencyKey, toRequestedBooking(request)),
                candidate -> booking.create(candidate, WriteOrigin.RESERVATION_POST));
    }

    public BookingRequestResponse get(Long id) {
        return bookingRequests.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Booking request " + id + " not found"));
    }

    private BookingRequestResult submitOnce(KeyedBooking keyed, UnaryOperator<Reservation> book) {
        return writeLock.call(() -> keys.findLive(keyed.key())
                .map(seen -> replay(seen, keyed.requested()))
                .orElseGet(() -> create(keyed, book)));
    }

    // A replay only reads, so it returns the booking as it is now and can never revive a
    // cancelled one.
    private BookingRequestResult replay(IdempotencyRecord seen, RequestedBooking requested) {
        if (!seen.request().equals(requested)) {
            throw new BookingRuleViolationException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different booking");
        }
        return new BookingRequestResult(get(seen.bookingRequestId()), true);
    }

    // The key is saved only after the booking succeeds, so a refused request leaves no trace and
    // the client can correct it and send it again with the same key.
    private BookingRequestResult create(KeyedBooking keyed, UnaryOperator<Reservation> book) {
        Reservation reservation = book.apply(keyed.requested().toReservation());
        BookingRequest saved = bookingRequests.save(
                new BookingRequest(null, reservation.getId(), clock.instant()));
        keys.remember(keyed, saved.id());
        return new BookingRequestResult(toResponse(saved), false);
    }

    private BookingRequestResponse toResponse(BookingRequest bookingRequest) {
        Reservation reservation = reservations.findById(bookingRequest.reservationId())
                .orElseThrow(() -> new IllegalStateException("Booking request "
                        + bookingRequest.id() + " points to missing reservation "
                        + bookingRequest.reservationId()));
        return new BookingRequestResponse(bookingRequest.id(), reservation.getStatus(),
                reservation.getId(), reservation.getTableId(), reservation.getDate(),
                reservation.getTime(),
                reservation.sitting(rules.sittingDuration()).end().toLocalTime(),
                reservation.getPartySize(), reservation.getGuestName(), reservation.getPhone());
    }

    private static RequestedBooking toRequestedBooking(ReservationRequest request) {
        return new RequestedBooking(request.tableId(), request.date(), request.time(),
                request.partySize(), request.guestName(), request.phone());
    }
}
