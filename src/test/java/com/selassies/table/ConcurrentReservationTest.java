package com.selassies.table;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.service.ReservationService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

// A single race can pass by luck, so the test runs many rounds, each on a fresh day,
// and releases all threads at the same instant.
@SpringBootTest
@DirtiesContext
class ConcurrentReservationTest {

    private static final int ROUNDS = 100;
    private static final int THREADS_PER_ROUND = 8;
    private static final LocalDate FIRST_DAY = LocalDate.of(2027, 1, 1);
    private static final LocalTime SITTING = LocalTime.of(19, 0);

    @Autowired
    private ReservationService reservations;

    @Test
    void allowsOnlyOneOfManySimultaneousBookingsForOneSlot() throws Exception {
        List<String> unexpectedDays = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int round = 0; round < ROUNDS; round++) {
                LocalDate day = FIRST_DAY.plusDays(round);
                long winners = raceForOneSlot(executor, day);
                int stored = reservations.list(day).size();
                if (winners != 1 || stored != 1) {
                    unexpectedDays.add(day + ": " + winners + " won, " + stored + " stored");
                }
            }
        }
        assertEquals(List.of(), unexpectedDays);
    }

    private long raceForOneSlot(ExecutorService executor, LocalDate day) throws Exception {
        CountDownLatch startingGun = new CountDownLatch(1);
        List<Future<Boolean>> attempts = new ArrayList<>();
        for (int i = 0; i < THREADS_PER_ROUND; i++) {
            attempts.add(executor.submit(() -> {
                startingGun.await();
                return tryToBook(day);
            }));
        }
        startingGun.countDown();
        long winners = 0;
        for (Future<Boolean> attempt : attempts) {
            winners += attempt.get() ? 1 : 0;
        }
        return winners;
    }

    // A refusal is the expected outcome for every thread but one, so it becomes a result the
    // race counts.
    private boolean tryToBook(LocalDate day) {
        try {
            reservations.create(new ReservationRequest(3L, day, SITTING, 2, "Racer", "0200000000"));
            return true;
        } catch (TableTakenException refused) {
            return false;
        }
    }
}
