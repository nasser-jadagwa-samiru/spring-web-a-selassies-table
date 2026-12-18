package com.selassies.table;

import static com.selassies.table.TestBooking.CHRISTMAS_EVE;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// The old POST /api/reservations with an optional Idempotency-Key. Without the header nothing
// about it changes; ReservationApiTest and ReservationRulesApiTest cover that.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationIdempotencyApiTest {

    private static final String KEY = "key-1";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions create(String key, TestBooking booking) throws Exception {
        return mockMvc.perform(post("/api/reservations").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    private ResultActions reservationsOnChristmasEve() throws Exception {
        return mockMvc.perform(get("/api/reservations").param("date", CHRISTMAS_EVE.date()));
    }

    @Test
    void createsAReservationWithAKey() throws Exception {
        create(KEY, CHRISTMAS_EVE)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/reservations/3")))
                .andExpect(jsonPath("$.id").value(3));
    }

    @Test
    void returnsTheSameReservationForARetry() throws Exception {
        create(KEY, CHRISTMAS_EVE);

        create(KEY, CHRISTMAS_EVE)
                .andExpect(status().isOk())
                .andExpect(header().string("Location", endsWith("/api/reservations/3")))
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(3));
        reservationsOnChristmasEve().andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void refusesAKeyReusedForADifferentReservation() throws Exception {
        create(KEY, CHRISTMAS_EVE);

        create(KEY, CHRISTMAS_EVE.at("18:00"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void reportsACancellationOnALateRetry() throws Exception {
        create(KEY, CHRISTMAS_EVE);
        mockMvc.perform(delete("/api/reservations/3"));

        create(KEY, CHRISTMAS_EVE)
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("RESERVATION_CANCELLED"));
    }

    @Test
    void doesNotReviveACancelledReservationOnALateRetry() throws Exception {
        create(KEY, CHRISTMAS_EVE);
        mockMvc.perform(delete("/api/reservations/3"));

        create(KEY, CHRISTMAS_EVE);

        reservationsOnChristmasEve().andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void refusesABlankKey() throws Exception {
        create("  ", CHRISTMAS_EVE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISSING"));
    }

    @Test
    void letsTheClientCorrectARefusedRequestWithTheSameKey() throws Exception {
        create(KEY, new TestBooking(1, "2026-12-24", "19:30", 3))
                .andExpect(status().isUnprocessableContent());

        create(KEY, CHRISTMAS_EVE).andExpect(status().isCreated());
    }

    @Test
    void keepsTheOldEndpointsRulesWithAKey() throws Exception {
        create(KEY, new TestBooking(3, "2026-12-12", "23:00", 3)).andExpect(status().isCreated());
    }

    @Test
    void recordsTheOldEndpointInTheHistory() throws Exception {
        create(KEY, CHRISTMAS_EVE);

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(jsonPath("$[0].via").value("POST /api/reservations"));
    }

    @Test
    void sharesKeysWithBookingRequests() throws Exception {
        mockMvc.perform(post("/api/booking-requests").header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(CHRISTMAS_EVE.json()));

        create(KEY, CHRISTMAS_EVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3));
        reservationsOnChristmasEve().andExpect(jsonPath("$.length()").value(1));
    }
}
