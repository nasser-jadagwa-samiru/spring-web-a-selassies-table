package com.selassies.table;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.selassies.table.model.BookingRequest;
import com.selassies.table.repository.BookingRequestRepository;
import com.selassies.table.service.BookingRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

// Reservations are never deleted, so a booking request always finds its reservation. This test
// breaks that on purpose, to show the guard fails loudly instead of returning a half-filled body.
@SpringBootTest
@Import(TestClockConfig.class)
@DirtiesContext
class BookingRequestIntegrityTest {

    private static final long MISSING_RESERVATION_ID = 99L;

    @Autowired
    private BookingRequestRepository bookingRequests;

    @Autowired
    private BookingRequestService service;

    @Test
    void refusesToShowABookingRequestWhoseReservationIsMissing() {
        BookingRequest orphan = bookingRequests.save(
                new BookingRequest(null, MISSING_RESERVATION_ID, TestClockConfig.NOW));

        assertThrows(IllegalStateException.class, () -> service.get(orphan.id()));
    }
}
