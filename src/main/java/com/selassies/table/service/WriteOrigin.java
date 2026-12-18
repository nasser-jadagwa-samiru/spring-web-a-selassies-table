package com.selassies.table.service;

// The request behind each history event, so the labels are written in one place only.
public enum WriteOrigin {
    BOOKING_REQUEST_POST("POST /api/booking-requests"),
    RESERVATION_POST("POST /api/reservations"),
    RESERVATION_PUT("PUT /api/reservations/{id}"),
    RESERVATION_DELETE("DELETE /api/reservations/{id}");

    private final String route;

    WriteOrigin(String route) {
        this.route = route;
    }

    public String describe(Long reservationId) {
        return route.replace("{id}", String.valueOf(reservationId));
    }
}
