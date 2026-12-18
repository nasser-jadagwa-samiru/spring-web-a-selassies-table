package com.selassies.table;

// A booking request body for the tests, so each test states only what it varies.
public record TestBooking(long tableId, String date, String time, int partySize) {

    public static final TestBooking CHRISTMAS_EVE = new TestBooking(3, "2026-12-24", "19:30", 3);

    public TestBooking at(String newTime) {
        return new TestBooking(tableId, date, newTime, partySize);
    }

    public TestBooking on(String newDate) {
        return new TestBooking(tableId, newDate, time, partySize);
    }

    public String json() {
        return """
                {"tableId":%d,"date":"%s","time":"%s","partySize":%d,
                 "guestName":"Yaa Boateng","phone":"0209988776"}
                """.formatted(tableId, date, time, partySize);
    }
}
