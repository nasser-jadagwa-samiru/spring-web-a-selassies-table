package com.selassies.table;

import static com.selassies.table.TestBooking.CHRISTMAS_EVE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

// Changing a table must not strand its upcoming bookings. CHRISTMAS_EVE books table 3 (4 seats)
// for a party of 3. The clock is at 2026-12-18, so the seeded 2026-12-12 bookings are past.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TableChangeApiTest {

    @Autowired
    private MockMvc mockMvc;

    private void bookTableThreeOnChristmasEve() throws Exception {
        mockMvc.perform(post("/api/booking-requests").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(CHRISTMAS_EVE.json()))
                .andExpect(status().isCreated());
    }

    private ResultActions changeTableThree(String label, int seats) throws Exception {
        return mockMvc.perform(put("/api/tables/3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"%s\",\"seats\":%d,\"area\":\"Main floor\"}"
                        .formatted(label, seats)));
    }

    @Test
    void refusesToDeleteATableWithAnUpcomingBooking() throws Exception {
        bookTableThreeOnChristmasEve();

        mockMvc.perform(delete("/api/tables/3"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_HAS_BOOKINGS"));
        mockMvc.perform(get("/api/tables/3")).andExpect(status().isOk());
    }

    @Test
    void deletesATableWhoseBookingsArePast() throws Exception {
        mockMvc.perform(delete("/api/tables/2")).andExpect(status().isNoContent());
    }

    @Test
    void deletesATableWhoseBookingsWereCancelled() throws Exception {
        bookTableThreeOnChristmasEve();
        mockMvc.perform(delete("/api/reservations/3"));

        mockMvc.perform(delete("/api/tables/3")).andExpect(status().isNoContent());
    }

    @Test
    void refusesToShrinkATableBelowABookedParty() throws Exception {
        bookTableThreeOnChristmasEve();

        changeTableThree("T3", 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEATS_BELOW_BOOKED_PARTY"));
        mockMvc.perform(get("/api/tables/3")).andExpect(jsonPath("$.seats").value(4));
    }

    @Test
    void allowsShrinkingATableToItsLargestBookedParty() throws Exception {
        bookTableThreeOnChristmasEve();

        changeTableThree("T3", 3).andExpect(status().isOk());
    }

    @Test
    void allowsRenamingATableWithBookings() throws Exception {
        bookTableThreeOnChristmasEve();

        changeTableThree("Corner table", 4)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Corner table"));
    }

    @Test
    void refusesToChangeATableThatDoesNotExist() throws Exception {
        mockMvc.perform(put("/api/tables/99").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"T9\",\"seats\":4,\"area\":\"Terrace\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void refusesToDeleteATableThatDoesNotExist() throws Exception {
        mockMvc.perform(delete("/api/tables/99")).andExpect(status().isNotFound());
    }
}
