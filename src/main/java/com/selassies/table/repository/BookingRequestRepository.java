package com.selassies.table.repository;

import com.selassies.table.model.BookingRequest;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class BookingRequestRepository {

    private final Map<Long, BookingRequest> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public BookingRequest save(BookingRequest request) {
        BookingRequest saved = request.id() != null
                ? request
                : request.withId(sequence.incrementAndGet());
        store.put(saved.id(), saved);
        return saved;
    }

    public Optional<BookingRequest> findById(Long id) {
        return Optional.ofNullable(store.get(id));
    }
}
