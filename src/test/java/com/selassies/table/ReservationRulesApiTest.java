package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Seed data: reservation 1 is table 2 (4 seats) on 2026-12-12 at 19:00 for 4;
// reservation 2 is table 1 (2 seats) at 20:00 for 2. A sitting lasts 2 hours.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationRulesApiTest {

    private static final String SEEDED_DAY = "2026-12-12";

    @Autowired
    private MockMvc mockMvc;

    record Booking(long tableId, String date, String time, int partySize) {
        String json() {
            return """
                    {"tableId":%d,"date":"%s","time":"%s","partySize":%d,
                     "guestName":"Esi Asante","phone":"0277000222"}
                    """.formatted(tableId, date, time, partySize);
        }
    }

    private ResultActions create(Booking booking) throws Exception {
        return mockMvc.perform(post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    private ResultActions update(long id, Booking booking) throws Exception {
        return mockMvc.perform(put("/api/reservations/" + id)
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    @ParameterizedTest(name = "{0} overlaps the 19:00 sitting")
    @ValueSource(strings = {"17:01", "19:00", "20:59"})
    void refusesABookingThatOverlapsAnotherSitting(String time) throws Exception {
        create(new Booking(2, SEEDED_DAY, time, 2))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"))
                .andExpect(jsonPath("$.message").value("Table 2 is booked 19:00–21:00"));
    }

    @ParameterizedTest(name = "{0} only touches the 19:00 sitting")
    @ValueSource(strings = {"17:00", "21:00"})
    void acceptsABookingThatOnlyTouchesAnotherSitting(String time) throws Exception {
        create(new Booking(2, SEEDED_DAY, time, 2)).andExpect(status().isCreated());
    }

    @Test
    void doesNotStoreARefusedBooking() throws Exception {
        create(new Booking(2, SEEDED_DAY, "19:30", 2));

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void catchesAnOverlapAcrossMidnight() throws Exception {
        create(new Booking(4, SEEDED_DAY, "23:30", 2)).andExpect(status().isCreated());

        create(new Booking(4, "2026-12-13", "00:30", 2)).andExpect(status().isConflict());
    }

    @Test
    void freesTheSlotOfACancelledReservation() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        create(new Booking(2, SEEDED_DAY, "19:00", 2)).andExpect(status().isCreated());
    }

    @Test
    void refusesAPartyLargerThanTheTable() throws Exception {
        create(new Booking(1, SEEDED_DAY, "13:00", 3))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PARTY_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("Table 1 seats 2, but the party is 3"));
    }

    @Test
    void refusesToMoveABookingOntoATakenSlot() throws Exception {
        update(2, new Booking(2, SEEDED_DAY, "19:30", 2))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"));
    }

    @Test
    void allowsMovingABookingWithinItsOwnSitting() throws Exception {
        update(1, new Booking(2, SEEDED_DAY, "19:30", 4)).andExpect(status().isOk());
    }

    @Test
    void refusesToMoveAPartyOntoATableTooSmall() throws Exception {
        update(1, new Booking(1, SEEDED_DAY, "13:00", 4))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PARTY_TOO_LARGE"));
    }

    @Test
    void keepsTheExistingNotFoundBodyWithoutACode() throws Exception {
        mockMvc.perform(get("/api/reservations/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void keepsTheExistingValidationBodyWithoutACode() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":3,\"partySize\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.code").doesNotExist());
    }
}
