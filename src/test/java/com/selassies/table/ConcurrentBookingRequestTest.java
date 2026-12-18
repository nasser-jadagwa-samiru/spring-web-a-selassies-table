package com.selassies.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

// Each round sends several requests for one slot at the same instant. A single race can pass
// by luck, so the tests run many rounds, each on a fresh day after the fixed test clock.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ConcurrentBookingRequestTest {

    private static final int ROUNDS = 50;
    private static final int REQUESTS_PER_ROUND = 8;
    private static final LocalDate FIRST_DAY = LocalDate.of(2027, 6, 1);
    private static final String BOOKING_REQUESTS = "/api/booking-requests";
    private static final String RESERVATIONS = "/api/reservations";
    private static final KeyScheme SAME_KEY = (round, attempt) -> "same-key-" + round;
    private static final KeyScheme KEY_PER_DINER =
            (round, attempt) -> "diner-" + round + "-" + attempt;

    @Autowired
    private MockMvc mockMvc;

    // Which Idempotency-Key the given attempt of the given round sends.
    @FunctionalInterface
    interface KeyScheme {
        String keyFor(int round, int attempt);
    }

    // One request wins with 201, every other one gets the losing status.
    record Race(String path, KeyScheme keys, HttpStatus losers) {
    }

    @Test
    void createsOneBookingWhenTheSameKeyArrivesSeveralTimesAtOnce() throws Exception {
        assertEquals(List.of(), unexpectedRounds(new Race(BOOKING_REQUESTS, SAME_KEY,
                HttpStatus.OK)));
    }

    @Test
    void createsOneReservationWhenTheSameKeyReachesTheOldEndpointAtOnce() throws Exception {
        assertEquals(List.of(), unexpectedRounds(new Race(RESERVATIONS, SAME_KEY,
                HttpStatus.OK)));
    }

    @Test
    void createsOneBookingWhenDifferentDinersRaceForOneSlot() throws Exception {
        assertEquals(List.of(), unexpectedRounds(new Race(BOOKING_REQUESTS, KEY_PER_DINER,
                HttpStatus.CONFLICT)));
    }

    // A round is unexpected unless exactly one request won, every other one lost, and the day
    // holds exactly one reservation.
    private List<String> unexpectedRounds(Race race) throws Exception {
        List<String> unexpected = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            List<Integer> statuses = run(race, round);
            int booked = reservationsOn(FIRST_DAY.plusDays(round));
            if (count(statuses, HttpStatus.CREATED) != 1
                    || count(statuses, race.losers()) != REQUESTS_PER_ROUND - 1
                    || booked != 1) {
                unexpected.add("round " + round + ": " + statuses + ", " + booked + " booked");
            }
        }
        return unexpected;
    }

    private List<Integer> run(Race race, int round) throws Exception {
        String body = new TestBooking(3, FIRST_DAY.plusDays(round).toString(), "19:00", 2).json();
        CountDownLatch startingGun = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> attempts = new ArrayList<>();
            for (int attempt = 0; attempt < REQUESTS_PER_ROUND; attempt++) {
                RequestBuilder request = post(race.path())
                        .header("Idempotency-Key", race.keys().keyFor(round, attempt))
                        .contentType(MediaType.APPLICATION_JSON).content(body);
                attempts.add(executor.submit(() -> {
                    startingGun.await();
                    return statusOf(request);
                }));
            }
            startingGun.countDown();
            return statusesOf(attempts);
        }
    }

    private int statusOf(RequestBuilder request) throws Exception {
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private int reservationsOn(LocalDate day) throws Exception {
        String list = mockMvc.perform(get(RESERVATIONS).param("date", day.toString()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(list, "$.length()");
    }

    private static List<Integer> statusesOf(List<Future<Integer>> attempts) throws Exception {
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> attempt : attempts) {
            statuses.add(attempt.get());
        }
        return statuses;
    }

    private static long count(List<Integer> statuses, HttpStatus status) {
        return statuses.stream().filter(code -> code == status.value()).count();
    }
}
