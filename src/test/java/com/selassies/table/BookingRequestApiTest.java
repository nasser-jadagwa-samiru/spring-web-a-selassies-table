package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static com.selassies.table.TestBooking.CHRISTMAS_EVE;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The clock is fixed at 2026-12-18 10:00 UTC.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BookingRequestApiTest {

    private static final String KEY_HEADER = "Idempotency-Key";
    private static final String INVALID_BODY = "{\"tableId\":3,\"partySize\":0}";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions submit(String key, TestBooking booking) throws Exception {
        return mockMvc.perform(post("/api/booking-requests").header(KEY_HEADER, key)
                .contentType(MediaType.APPLICATION_JSON).content(booking.json()));
    }

    @Test
    void createsABookingAndPointsToIt() throws Exception {
        submit("key-1", CHRISTMAS_EVE)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/booking-requests/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reservationId").value(3))
                .andExpect(jsonPath("$.time").value("19:30:00"))
                .andExpect(jsonPath("$.endsAt").value("21:30:00"))
                .andExpect(jsonPath("$.guestName").value("Yaa Boateng"));
    }

    @Test
    void readsTheBookingRequestBack() throws Exception {
        submit("key-1", CHRISTMAS_EVE);

        mockMvc.perform(get("/api/booking-requests/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reservationId").value(3))
                .andExpect(jsonPath("$.endsAt").value("21:30:00"));
    }

    @Test
    void makesTheReservationVisibleThroughTheExistingEndpoint() throws Exception {
        submit("key-1", CHRISTMAS_EVE);

        mockMvc.perform(get("/api/reservations/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestName").value("Yaa Boateng"));
    }

    @Test
    void recordsWhereTheReservationCameFrom() throws Exception {
        submit("key-1", CHRISTMAS_EVE);

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(jsonPath("$[0].via").value("POST /api/booking-requests"));
    }

    @Test
    void refusesARequestWithoutAKey() throws Exception {
        mockMvc.perform(post("/api/booking-requests")
                        .contentType(MediaType.APPLICATION_JSON).content(CHRISTMAS_EVE.json()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISSING"));
    }

    @Test
    void refusesABlankKey() throws Exception {
        submit("  ", CHRISTMAS_EVE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISSING"));
    }

    @Test
    void namesEachInvalidField() throws Exception {
        mockMvc.perform(post("/api/booking-requests").header(KEY_HEADER, "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(INVALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.fields.partySize").exists());
    }

    @Test
    void reportsInvalidFieldsBeforeAMissingKey() throws Exception {
        mockMvc.perform(post("/api/booking-requests")
                        .contentType(MediaType.APPLICATION_JSON).content(INVALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void refusesAnUnknownTable() throws Exception {
        submit("key-1", new TestBooking(99, "2026-12-24", "19:30", 3))
                .andExpect(status().isNotFound());
    }

    @Test
    void refusesToReadAnUnknownBookingRequest() throws Exception {
        mockMvc.perform(get("/api/booking-requests/99")).andExpect(status().isNotFound());
    }

    @Test
    void refusesAPartyLargerThanTheTable() throws Exception {
        submit("key-1", new TestBooking(1, "2026-12-24", "19:30", 3))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PARTY_TOO_LARGE"));
    }

    @ParameterizedTest(name = "{0} is in the past")
    @ValueSource(strings = {"2026-12-17", "2026-12-18"})
    void refusesABookingInThePast(String date) throws Exception {
        submit("key-1", CHRISTMAS_EVE.on(date).at("09:30"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BOOKING_IN_PAST"));
    }

    @ParameterizedTest(name = "{0} is within opening hours")
    @ValueSource(strings = {"12:00", "20:00"})
    void acceptsTheFirstAndLastSittings(String time) throws Exception {
        submit("key-1", CHRISTMAS_EVE.at(time)).andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0} is outside opening hours")
    @ValueSource(strings = {"11:30", "20:30"})
    void refusesAStartOutsideOpeningHours(String time) throws Exception {
        submit("key-1", CHRISTMAS_EVE.at(time))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("OUTSIDE_OPENING_HOURS"));
    }

    @Test
    void refusesATakenTableForAnotherDiner() throws Exception {
        submit("key-1", CHRISTMAS_EVE);

        submit("key-2", CHRISTMAS_EVE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"));
    }
}
