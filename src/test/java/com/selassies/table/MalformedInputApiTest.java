package com.selassies.table;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

// Input that cannot even be read must still get the ApiError shape, naming the bad field.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class MalformedInputApiTest {

    private static final String NOT_JSON = "Request body is missing or is not valid JSON";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void namesABodyFieldWithAValueOfTheWrongType() throws Exception {
        mockMvc.perform(post("/api/booking-requests").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TestBooking.CHRISTMAS_EVE.json().replace("19:30", "25:99")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(jsonPath("$.fields.time").exists())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void namesANumberFieldSentAsText() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(TestBooking.CHRISTMAS_EVE.json().replace("\"partySize\":3",
                                "\"partySize\":\"three\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.partySize").exists());
    }

    @Test
    void explainsABodyThatIsNotJson() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOT_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void explainsABookingRequestBodyThatIsNotJson() throws Exception {
        mockMvc.perform(post("/api/booking-requests").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOT_JSON));
    }

    @Test
    void explainsAMissingBody() throws Exception {
        mockMvc.perform(post("/api/tables").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOT_JSON));
    }

    @Test
    void namesABadDateFilter() throws Exception {
        mockMvc.perform(get("/api/reservations").param("date", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists());
    }

    @Test
    void namesAnIdThatIsNotANumber() throws Exception {
        mockMvc.perform(get("/api/reservations/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.id").exists());
    }
}
