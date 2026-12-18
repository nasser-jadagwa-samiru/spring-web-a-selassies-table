package com.selassies.table.repository;

import com.selassies.table.model.BookingRequest;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

@Repository
public class BookingRequestRepository {

    private final Map<Long, BookingRequest> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    // A booking request is never changed once made, so saving always stores a new one.
    public BookingRequest save(BookingRequest request) {
        BookingRequest saved = request.withId(sequence.incrementAndGet());
        store.put(saved.id(), saved);
        return saved;
    }

    public Optional<BookingRequest> findById(Long id) {
        return Optional.ofNullable(store.get(id));
    }
}
