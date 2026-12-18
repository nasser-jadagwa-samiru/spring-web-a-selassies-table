package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Each round sends several requests for one slot at the same instant. A single race can pass
// by luck, so the tests run many rounds, each on a fresh future day.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ConcurrentBookingRequestTest {

    private static final int ROUNDS = 50;
    private static final int REQUESTS_PER_ROUND = 8;
    private static final LocalDate FIRST_DAY = LocalDate.of(2027, 6, 1);
    private static final String BOOKING_REQUESTS = "/api/booking-requests";
    private static final String RESERVATIONS = "/api/reservations";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createsOneBookingWhenTheSameKeyArrivesSeveralTimesAtOnce() throws Exception {
        List<String> unexpectedRounds = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            String key = "same-key-" + round;
            LocalDate day = FIRST_DAY.plusDays(round);
            List<Integer> statuses = race(BOOKING_REQUESTS, day, attempt -> key);
            if (count(statuses, 201) != 1 || count(statuses, 200) != REQUESTS_PER_ROUND - 1) {
                unexpectedRounds.add("round " + round + ": " + statuses);
            }
        }
        assertEquals(List.of(), unexpectedRounds);
    }

    @Test
    void createsOneReservationWhenTheSameKeyReachesTheOldEndpointAtOnce() throws Exception {
        List<String> unexpectedRounds = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            String key = "old-endpoint-key-" + round;
            LocalDate day = FIRST_DAY.plusDays(round);
            List<Integer> statuses = race(RESERVATIONS, day, attempt -> key);
            if (count(statuses, 201) != 1 || count(statuses, 200) != REQUESTS_PER_ROUND - 1) {
                unexpectedRounds.add("round " + round + ": " + statuses);
            }
        }
        assertEquals(List.of(), unexpectedRounds);
    }

    @Test
    void createsOneBookingWhenDifferentDinersRaceForOneSlot() throws Exception {
        List<String> unexpectedRounds = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            String keyPrefix = "diner-" + round + "-";
            LocalDate day = FIRST_DAY.plusDays(round);
            List<Integer> statuses = race(BOOKING_REQUESTS, day, attempt -> keyPrefix + attempt);
            if (count(statuses, 201) != 1 || count(statuses, 409) != REQUESTS_PER_ROUND - 1) {
                unexpectedRounds.add("round " + round + ": " + statuses);
            }
        }
        assertEquals(List.of(), unexpectedRounds);
    }

    private List<Integer> race(String path, LocalDate day, IntFunction<String> keyForAttempt)
            throws Exception {
        String body = new TestBooking(3, day.toString(), "19:00", 2).json();
        CountDownLatch startingGun = new CountDownLatch(1);
        List<Future<Integer>> attempts = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int attempt = 0; attempt < REQUESTS_PER_ROUND; attempt++) {
                String key = keyForAttempt.apply(attempt);
                attempts.add(executor.submit(() -> {
                    startingGun.await();
                    return mockMvc.perform(post(path)
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON).content(body))
                            .andReturn().getResponse().getStatus();
                }));
            }
            startingGun.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> attempt : attempts) {
                statuses.add(attempt.get());
            }
            return statuses;
        }
    }

    private static long count(List<Integer> statuses, int status) {
        return statuses.stream().filter(s -> s == status).count();
    }
}
