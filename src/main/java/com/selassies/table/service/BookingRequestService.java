package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.dto.BookingRequestResponse;
import com.selassies.table.dto.BookingRequestResult;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.IdempotencyKeyMissingException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.model.BookingRequest;
import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.RequestedBooking;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.BookingRequestRepository;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.function.Consumer;

// The retry-safe way to reserve a table. The key lookup and the create run under the same write
// lock as every other reservation write, so a key is never seen as new by two requests at once.
// The old POST /api/reservations uses the same path when it is sent a key, so keys are shared
// and one key means one booking whichever endpoint it reaches.
@Service
public class BookingRequestService {

    // Where a booking came from (for its history) and the checks that endpoint adds to the
    // shared booking rules. The old endpoint adds none, so its existing clients keep working.
    private record Channel(String via, Consumer<RequestedBooking> extraChecks) {
    }

    private final Channel bookingRequestsChannel =
            new Channel("POST /api/booking-requests", this::requireBookableTime);
    private final Channel reservationsChannel =
            new Channel("POST /api/reservations", requested -> { });

    private final BookingService booking;
    private final BookingRequestRepository bookingRequests;
    private final IdempotencyRepository idempotencyKeys;
    private final ReservationRepository reservations;
    private final ReservationRules rules;
    private final ReservationWriteLock writeLock;
    private final Clock clock;

    public BookingRequestService(BookingService booking, BookingRequestRepository bookingRequests,
                                 IdempotencyRepository idempotencyKeys,
                                 ReservationRepository reservations, ReservationRules rules,
                                 ReservationWriteLock writeLock, Clock clock) {
        this.booking = booking;
        this.bookingRequests = bookingRequests;
        this.idempotencyKeys = idempotencyKeys;
        this.reservations = reservations;
        this.rules = rules;
        this.writeLock = writeLock;
        this.clock = clock;
    }

    public BookingRequestResult submit(String idempotencyKey, ReservationRequest request) {
        return submitThrough(bookingRequestsChannel, new KeyedBooking(idempotencyKey, request));
    }

    // For the old endpoint: retry-safe like submit, but with that endpoint's rules.
    public BookingRequestResult submitToReservations(String idempotencyKey,
                                                     ReservationRequest request) {
        return submitThrough(reservationsChannel, new KeyedBooking(idempotencyKey, request));
    }

    private BookingRequestResult submitThrough(Channel channel, KeyedBooking keyed) {
        return writeLock.run(() -> idempotencyKeys.findByKey(keyed.key())
                .filter(seen -> !seen.isExpiredAt(clock.instant(), rules.idempotencyKeyLifetime()))
                .map(seen -> replay(seen, keyed.requested()))
                .orElseGet(() -> create(channel, keyed)));
    }

    public BookingRequestResponse get(Long id) {
        return bookingRequests.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException("Booking request " + id + " not found"));
    }

    // Lookups already ignore expired keys; this only stops them piling up in memory.
    @Scheduled(fixedRateString = "PT1H")
    public void removeExpiredKeys() {
        idempotencyKeys.removeExpired(clock.instant(), rules.idempotencyKeyLifetime());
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
    private BookingRequestResult create(Channel channel, KeyedBooking keyed) {
        RequestedBooking requested = keyed.requested();
        channel.extraChecks().accept(requested);
        Reservation reservation = booking.create(requested.toReservation(), channel.via());
        BookingRequest saved = bookingRequests.save(
                new BookingRequest(null, reservation.getId(), clock.instant()));
        idempotencyKeys.save(
                new IdempotencyRecord(keyed.key(), requested, saved.id(), clock.instant()));
        return new BookingRequestResult(toResponse(saved), false);
    }

    private void requireBookableTime(RequestedBooking requested) {
        requireFuture(requested);
        requireOpeningHours(requested);
    }

    // The clock is UTC, which is also the restaurant's local time (Accra).
    private void requireFuture(RequestedBooking requested) {
        if (!requested.start().isAfter(LocalDateTime.now(clock))) {
            throw new BookingRuleViolationException(ErrorCode.BOOKING_IN_PAST,
                    "A booking must start after now");
        }
    }

    private void requireOpeningHours(RequestedBooking requested) {
        if (!rules.isWithinOpeningHours(requested.time())) {
            throw new BookingRuleViolationException(ErrorCode.OUTSIDE_OPENING_HOURS,
                    "A booking must start between %s and %s"
                            .formatted(rules.firstSitting(), rules.lastSitting()));
        }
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

    // The key is checked here, before the lock, so a request without one never waits for it.
    private record KeyedBooking(String key, RequestedBooking requested) {

        KeyedBooking(String key, ReservationRequest request) {
            this(requireKey(key), new RequestedBooking(request.tableId(), request.date(),
                    request.time(), request.partySize(), request.guestName(), request.phone()));
        }

        private static String requireKey(String key) {
            if (key == null || key.isBlank()) {
                throw new IdempotencyKeyMissingException();
            }
            return key;
        }
    }
}
