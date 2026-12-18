package com.selassies.table.controller;

import com.selassies.table.dto.BookingRequestResponse;
import com.selassies.table.dto.BookingRequestResult;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.service.BookingRequestService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/booking-requests")
public class BookingRequestController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENCY_REPLAYED = "Idempotency-Replayed";

    private final BookingRequestService service;

    public BookingRequestController(BookingRequestService service) {
        this.service = service;
    }

    // The header is optional here only so the service can answer a missing key with its own 400.
    @PostMapping
    public ResponseEntity<BookingRequestResponse> submit(
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody ReservationRequest request) {
        BookingRequestResult result = service.submit(idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(result.booking().id()).toUri();
        if (result.replayed()) {
            return ResponseEntity.ok().location(location)
                    .header(IDEMPOTENCY_REPLAYED, "true").body(result.booking());
        }
        return ResponseEntity.created(location).body(result.booking());
    }

    @GetMapping("/{id}")
    public BookingRequestResponse get(@PathVariable Long id) {
        return service.get(id);
    }
}
