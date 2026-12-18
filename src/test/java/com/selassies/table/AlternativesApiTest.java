package com.selassies.table;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Tables: 1 seats 2 (Window), 2 and 3 seat 4 (Main floor), 4 seats 6 (Terrace).
// Opening hours 12:00-20:00, sittings of 2 hours, clock at 2026-12-18 10:00 UTC.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AlternativesApiTest {

    private static final String CHRISTMAS_EVE_DATE = "2026-12-24";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestClock clock;

    private int nextKey;

    private ResultActions submit(TestBooking booking) throws Exception {
        nextKey++;
        return mockMvc.perform(post("/api/booking-requests")
                .header("Idempotency-Key", "key-" + nextKey)
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    @Test
    void suggestsTheNearestFreeTimesAtTheSameTable() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:00", 3));

        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:30", 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.alternatives.sameTable")
                        .value(contains("17:00:00", "16:30:00", "16:00:00")));
    }

    @Test
    void suggestsOtherTablesBigEnoughForTheParty() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:00", 3));

        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:30", 3))
                .andExpect(jsonPath("$.alternatives.sameTime[*].tableId").value(contains(2, 4)))
                .andExpect(jsonPath("$.alternatives.sameTime[0].seats").value(4))
                .andExpect(jsonPath("$.alternatives.sameTime[0].area").value("Main floor"));
    }

    @Test
    void listsTablesInTheSameAreaFirst() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:00", 2));

        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:30", 2))
                .andExpect(jsonPath("$.alternatives.sameTime[*].tableId").value(contains(2, 1, 4)));
    }

    @Test
    void leavesOutATableThatIsTakenToo() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:00", 3));
        submit(new TestBooking(2, CHRISTMAS_EVE_DATE, "19:00", 3));

        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:30", 3))
                .andExpect(jsonPath("$.alternatives.sameTime[*].tableId").value(contains(4)));
    }

    @Test
    void neverSuggestsATimeBeforeOpening() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "12:00", 3));

        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "12:30", 3))
                .andExpect(jsonPath("$.alternatives.sameTable")
                        .value(contains("14:00:00", "14:30:00", "15:00:00")));
    }

    @Test
    void neverSuggestsATimeThatHasPassed() throws Exception {
        submit(new TestBooking(3, "2026-12-18", "14:00", 3));
        clock.advance(Duration.ofHours(3).plusMinutes(50));

        submit(new TestBooking(3, "2026-12-18", "14:30", 3))
                .andExpect(jsonPath("$.alternatives.sameTable")
                        .value(contains("16:00:00", "16:30:00", "17:00:00")));
    }

    @Test
    void ignoresTheMovedBookingsOwnSittingWhenSuggesting() throws Exception {
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:00", 3));
        submit(new TestBooking(3, CHRISTMAS_EVE_DATE, "15:00", 3));

        mockMvc.perform(put("/api/reservations/4").contentType(MediaType.APPLICATION_JSON)
                        .content(new TestBooking(3, CHRISTMAS_EVE_DATE, "19:30", 3).json()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.alternatives.sameTable")
                        .value(contains("17:00:00", "16:30:00", "16:00:00")));
    }

    @Test
    void offersNoAlternativesOnADayThatHasPassed() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(new TestBooking(2, "2026-12-12", "19:30", 2).json()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.alternatives.sameTable").isEmpty())
                .andExpect(jsonPath("$.alternatives.sameTime").isEmpty());
    }

    @Test
    void leavesAlternativesOutOfOtherErrors() throws Exception {
        submit(new TestBooking(1, CHRISTMAS_EVE_DATE, "19:30", 3))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.alternatives").doesNotExist());
    }
}
