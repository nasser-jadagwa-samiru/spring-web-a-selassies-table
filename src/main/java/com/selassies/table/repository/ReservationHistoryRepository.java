package com.selassies.table.repository;

import com.selassies.table.model.ReservationEvent;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Repository
public class ReservationHistoryRepository {

    private final Map<Long, List<ReservationEvent>> eventsByReservation = new ConcurrentHashMap<>();

    public void append(ReservationEvent event) {
        eventsByReservation
                .computeIfAbsent(event.reservationId(), id -> new CopyOnWriteArrayList<>())
                .add(event);
    }

    public List<ReservationEvent> findByReservationId(Long reservationId) {
        return List.copyOf(eventsByReservation.getOrDefault(reservationId, List.of()));
    }
}
