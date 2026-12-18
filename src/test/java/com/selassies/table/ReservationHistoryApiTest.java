package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ReservationHistoryApiTest.FixedClock.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationHistoryApiTest {

    private static final String NOW = "2026-12-18T10:00:00Z";

    private static final String BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC);
        }
    }

    @Test
    void recordsACreatedReservation() throws Exception {
        mockMvc.perform(post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(BODY));

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("CREATED"))
                .andExpect(jsonPath("$[0].at").value(NOW))
                .andExpect(jsonPath("$[0].via").value("POST /api/reservations"))
                .andExpect(jsonPath("$[0].before").value(nullValue()))
                .andExpect(jsonPath("$[0].after.status").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].after.guestName").value("Yaa Boateng"));
    }

    @Test
    void recordsAnUpdateWithTheValuesBeforeAndAfter() throws Exception {
        mockMvc.perform(put("/api/reservations/2")
                .contentType(MediaType.APPLICATION_JSON).content(BODY));

        mockMvc.perform(get("/api/reservations/2/history"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("UPDATED"))
                .andExpect(jsonPath("$[0].via").value("PUT /api/reservations/2"))
                .andExpect(jsonPath("$[0].before.tableId").value(1))
                .andExpect(jsonPath("$[0].before.guestName").value("Kofi Mensah"))
                .andExpect(jsonPath("$[0].after.tableId").value(3))
                .andExpect(jsonPath("$[0].after.guestName").value("Yaa Boateng"));
    }

    @Test
    void recordsACancellationAndStillShowsItsHistory() throws Exception {
        mockMvc.perform(delete("/api/reservations/1"));

        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("CANCELLED"))
                .andExpect(jsonPath("$[0].via").value("DELETE /api/reservations/1"))
                .andExpect(jsonPath("$[0].before.status").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].after.status").value("CANCELLED"));
    }

    @Test
    void listsEventsOldestFirst() throws Exception {
        mockMvc.perform(post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(BODY));
        mockMvc.perform(put("/api/reservations/3").contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("19:30", "18:00")));
        mockMvc.perform(delete("/api/reservations/3"));

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(jsonPath("$[*].action")
                        .value(contains("CREATED", "UPDATED", "CANCELLED")));
    }

    @Test
    void returnsAnEmptyHistoryForASeededReservation() throws Exception {
        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void refusesHistoryForAReservationThatNeverExisted() throws Exception {
        mockMvc.perform(get("/api/reservations/99/history")).andExpect(status().isNotFound());
    }
}
