package com.selassies.table;

import static com.selassies.table.TestBooking.CHRISTMAS_EVE;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

// What happens when the same Idempotency-Key arrives more than once (design note §6).
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BookingRequestRetryTest {

    private static final String KEY = "key-1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestClock clock;

    private ResultActions submit(TestBooking booking) throws Exception {
        return mockMvc.perform(post("/api/booking-requests").header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    private ResultActions reservationsOnChristmasEve() throws Exception {
        return mockMvc.perform(get("/api/reservations").param("date", CHRISTMAS_EVE.date()));
    }

    @Test
    void returnsTheSameBookingForARetry() throws Exception {
        submit(CHRISTMAS_EVE);

        submit(CHRISTMAS_EVE)
                .andExpect(status().isOk())
                .andExpect(header().string("Location", endsWith("/api/booking-requests/1")))
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.reservationId").value(3));
    }

    @Test
    void createsNoSecondReservationForARetry() throws Exception {
        submit(CHRISTMAS_EVE);
        submit(CHRISTMAS_EVE);

        reservationsOnChristmasEve().andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void refusesAKeyReusedForADifferentBooking() throws Exception {
        submit(CHRISTMAS_EVE);

        submit(CHRISTMAS_EVE.at("18:00"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        reservationsOnChristmasEve()
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].time").value("19:30:00"));
    }

    @Test
    void showsACancellationOnALateRetry() throws Exception {
        submit(CHRISTMAS_EVE);
        mockMvc.perform(delete("/api/reservations/3"));

        submit(CHRISTMAS_EVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void doesNotReviveACancelledBookingOnALateRetry() throws Exception {
        submit(CHRISTMAS_EVE);
        mockMvc.perform(delete("/api/reservations/3"));

        submit(CHRISTMAS_EVE);

        reservationsOnChristmasEve().andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void showsAnUpdateOnALateRetry() throws Exception {
        submit(CHRISTMAS_EVE);
        mockMvc.perform(put("/api/reservations/3").contentType(MediaType.APPLICATION_JSON)
                .content(CHRISTMAS_EVE.at("18:00").json()));

        submit(CHRISTMAS_EVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.time").value("18:00:00"))
                .andExpect(jsonPath("$.endsAt").value("20:00:00"));
    }

    @Test
    void letsTheClientCorrectARefusedRequestWithTheSameKey() throws Exception {
        submit(new TestBooking(1, "2026-12-24", "19:30", 3))
                .andExpect(status().isUnprocessableContent());

        submit(CHRISTMAS_EVE).andExpect(status().isCreated());
    }

    @Test
    void stillReplaysAKeyThatIsExactlyADayOld() throws Exception {
        submit(CHRISTMAS_EVE);
        clock.advance(Duration.ofHours(24));

        submit(CHRISTMAS_EVE).andExpect(status().isOk());
    }

    @Test
    void treatsAKeyOlderThanADayAsANewRequest() throws Exception {
        submit(CHRISTMAS_EVE);
        clock.advance(Duration.ofHours(24).plusSeconds(1));

        submit(CHRISTMAS_EVE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"));
    }
}
