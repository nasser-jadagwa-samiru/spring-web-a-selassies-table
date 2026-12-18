package com.selassies.table;

import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationStatus;
import com.selassies.table.repository.ReservationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationCancellationTest {

    private static final String UPDATE_BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReservationRepository reservations;

    @Test
    void keepsACancelledReservationOnRecord() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        Reservation kept = reservations.findById(1L).orElseThrow();
        assertAll(
                () -> assertEquals(ReservationStatus.CANCELLED, kept.getStatus()),
                () -> assertNotNull(kept.getCancelledAt()),
                () -> assertEquals("Ama Owusu", kept.getGuestName()));
    }

    @Test
    void leavesACancelledReservationOutOfTheList() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        mockMvc.perform(get("/api/reservations"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(2));
    }

    @Test
    void leavesACancelledReservationOutOfTheListForItsDate() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        mockMvc.perform(get("/api/reservations").param("date", "2026-12-12"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void refusesToUpdateACancelledReservation() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        mockMvc.perform(put("/api/reservations/1")
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isNotFound());
        assertEquals(ReservationStatus.CANCELLED,
                reservations.findById(1L).orElseThrow().getStatus());
    }

    @Test
    void refusesToCancelAReservationTwice() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNotFound());
    }
}
