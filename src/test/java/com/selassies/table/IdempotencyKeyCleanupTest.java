package com.selassies.table;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.service.BookingRequestService;
import com.selassies.table.service.IdempotencyKeys;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

// Expired keys are already ignored on lookup; the cleanup only stops them piling up in memory.
@SpringBootTest
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class IdempotencyKeyCleanupTest {

    private static final ReservationRequest CHRISTMAS_EVE_REQUEST = new ReservationRequest(
            3L, LocalDate.of(2026, 12, 24), LocalTime.of(19, 30), 3, "Yaa Boateng", "0209988776");

    @Autowired
    private BookingRequestService bookingRequests;

    @Autowired
    private IdempotencyKeys keys;

    @Autowired
    private IdempotencyRepository storedKeys;

    @Autowired
    private TestClock clock;

    @Test
    void removesAKeyOlderThanADay() {
        bookingRequests.submit("old-key", CHRISTMAS_EVE_REQUEST);
        clock.advance(Duration.ofHours(25));

        keys.removeExpired();

        assertTrue(storedKeys.findByKey("old-key").isEmpty());
    }

    @Test
    void keepsAKeyYoungerThanADay() {
        bookingRequests.submit("recent-key", CHRISTMAS_EVE_REQUEST);
        clock.advance(Duration.ofHours(23));

        keys.removeExpired();

        assertTrue(storedKeys.findByKey("recent-key").isPresent());
    }
}
