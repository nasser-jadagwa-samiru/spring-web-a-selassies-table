package com.selassies.table;

import static com.selassies.table.TestBooking.CHRISTMAS_EVE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

// Each limit is tested on both sides of its edge. The extreme dates used to end in a 500.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class InputLimitsApiTest {

    private static final String RESERVATIONS = "/api/reservations";
    private static final String BOOKING_REQUESTS = "/api/booking-requests";
    private static final String TABLES = "/api/tables";

    @Autowired
    private MockMvc mockMvc;

    // A table body, so each table test states only what it varies.
    record TableBody(String label, int seats, String area) {
        String json() {
            return """
                    {"label":"%s","seats":%d,"area":"%s"}""".formatted(label, seats, area);
        }
    }

    private ResultActions send(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"+999999999-12-31", "-999999999-01-01", "+10000-01-01"})
    void refusesADateWithoutAFourDigitYear(String date) throws Exception {
        send(RESERVATIONS, CHRISTMAS_EVE.on(date).at("23:00").json())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists());
    }

    @Test
    void acceptsTheLastSupportedDateEvenWhenTheSittingEndsAfterIt() throws Exception {
        send(RESERVATIONS, CHRISTMAS_EVE.on("9999-12-31").at("23:00").json())
                .andExpect(status().isCreated());
    }

    @Test
    void suggestsAlternativesOnTheFirstSupportedDate() throws Exception {
        String firstDay = CHRISTMAS_EVE.on("0001-01-01").at("00:30").json();
        send(RESERVATIONS, firstDay);

        send(RESERVATIONS, firstDay).andExpect(status().isConflict());
    }

    @Test
    void refusesAnUnsupportedDateOnABookingRequest() throws Exception {
        mockMvc.perform(post(BOOKING_REQUESTS)
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CHRISTMAS_EVE.on("+999999999-12-31").json()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").exists());
    }

    @Test
    void acceptsATableWithTheMostSeats() throws Exception {
        send(TABLES, new TableBody("T5", 20, "Terrace").json()).andExpect(status().isCreated());
    }

    @Test
    void refusesATableWithTooManySeats() throws Exception {
        send(TABLES, new TableBody("T5", 21, "Terrace").json())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.seats").exists());
    }

    @Test
    void acceptsTableTextAtTheLongestLength() throws Exception {
        send(TABLES, new TableBody("L".repeat(50), 4, "A".repeat(50)).json())
                .andExpect(status().isCreated());
    }

    @Test
    void refusesATableLabelThatIsTooLong() throws Exception {
        send(TABLES, new TableBody("L".repeat(51), 4, "Terrace").json())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.label").exists());
    }

    @Test
    void refusesATableAreaThatIsTooLong() throws Exception {
        send(TABLES, new TableBody("T5", 4, "A".repeat(51)).json())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.area").exists());
    }

    @Test
    void acceptsGuestDetailsAtTheLongestLength() throws Exception {
        send(RESERVATIONS, guest("N".repeat(100), "0".repeat(20)))
                .andExpect(status().isCreated());
    }

    @Test
    void refusesAGuestNameThatIsTooLong() throws Exception {
        send(RESERVATIONS, guest("N".repeat(101), "0209988776"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.guestName").exists());
    }

    @Test
    void refusesAPhoneNumberThatIsTooLong() throws Exception {
        send(RESERVATIONS, guest("Guest", "0".repeat(21)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.phone").exists());
    }

    @Test
    void acceptsAKeyAtTheLongestLength() throws Exception {
        sendWithKey(BOOKING_REQUESTS, "k".repeat(255)).andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "on {0}")
    @ValueSource(strings = {BOOKING_REQUESTS, RESERVATIONS})
    void refusesAKeyThatIsTooLong(String path) throws Exception {
        sendWithKey(path, "k".repeat(256))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_TOO_LONG"));
    }

    private ResultActions sendWithKey(String path, String key) throws Exception {
        return mockMvc.perform(post(path).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(CHRISTMAS_EVE.json()));
    }

    private static String guest(String guestName, String phone) {
        return """
                {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
                 "guestName":"%s","phone":"%s"}""".formatted(guestName, phone);
    }
}
