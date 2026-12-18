package com.selassies.table.service;

import com.selassies.table.dto.ReservationEventResponse;
import com.selassies.table.dto.ReservationStateResponse;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationAction;
import com.selassies.table.model.ReservationEvent;
import com.selassies.table.repository.ReservationHistoryRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ReservationHistoryService {

    private final ReservationHistoryRepository history;
    private final Clock clock;

    public ReservationHistoryService(ReservationHistoryRepository history, Clock clock) {
        this.history = history;
        this.clock = clock;
    }

    public void recordCreated(Reservation created, WriteOrigin origin) {
        history.append(new ReservationEvent(created.getId(), ReservationAction.CREATED,
                clock.instant(), origin.describe(created.getId()), null, created));
    }

    public void recordUpdated(Reservation before, Reservation after) {
        history.append(new ReservationEvent(after.getId(), ReservationAction.UPDATED,
                clock.instant(), WriteOrigin.RESERVATION_PUT.describe(after.getId()), before,
                after));
    }

    public void recordCancelled(Reservation before, Reservation after) {
        history.append(new ReservationEvent(after.getId(), ReservationAction.CANCELLED,
                clock.instant(), WriteOrigin.RESERVATION_DELETE.describe(after.getId()), before,
                after));
    }

    public List<ReservationEventResponse> listFor(Long reservationId) {
        return history.findByReservationId(reservationId).stream().map(this::toResponse).toList();
    }

    private ReservationEventResponse toResponse(ReservationEvent event) {
        return new ReservationEventResponse(event.action(), event.at(), event.via(),
                toState(event.before()), toState(event.after()));
    }

    private ReservationStateResponse toState(Reservation reservation) {
        if (reservation == null) {
            return null;
        }
        return new ReservationStateResponse(reservation.getStatus(), reservation.getTableId(),
                reservation.getDate(), reservation.getTime(), reservation.getPartySize(),
                reservation.getGuestName(), reservation.getPhone());
    }
}
