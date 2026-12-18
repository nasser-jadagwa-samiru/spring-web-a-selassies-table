package com.selassies.table.controller;

import com.selassies.table.dto.BookingRequestResponse;
import com.selassies.table.dto.BookingRequestResult;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.service.BookingRequestService;
import com.selassies.table.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/booking-requests")
@Tag(name = "Booking requests",
        description = "Reserve a table safely over an unreliable connection")
public class BookingRequestController {

    private static final String READ_IT_HERE = "Where the booking request can be read";

    private final BookingRequestService service;

    public BookingRequestController(BookingRequestService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Reserve a table, safe to retry",
            description = "Send the same Idempotency-Key with every retry of one booking. "
                    + "A repeat with the same key and body creates nothing new.")
    @ApiResponse(responseCode = "201", description = "Booking created",
            headers = @Header(name = "Location", description = READ_IT_HERE,
                    schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "200",
            description = "A retry: the key and body were seen before, nothing new was "
                    + "created, and the booking request is returned as it is now (it may "
                    + "since be CANCELLED)",
            headers = {
                    @Header(name = "Location", description = READ_IT_HERE,
                            schema = @Schema(type = "string")),
                    @Header(name = IdempotencyHeaders.REPLAYED,
                            description = "Always true on a retry",
                            schema = @Schema(type = "string"))})
    @ApiResponse(responseCode = "400",
            description = "IDEMPOTENCY_KEY_MISSING; IDEMPOTENCY_KEY_TOO_LONG (over 255 "
                    + "characters); invalid or unreadable fields, named in "
                    + "fields; or a body that is not JSON",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409",
            description = "TABLE_TAKEN: the table is booked for an overlapping sitting; "
                    + "alternatives lists free times at that table and other free tables",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422",
            description = "Well-formed but impossible: PARTY_TOO_LARGE, BOOKING_IN_PAST, "
                    + "OUTSIDE_OPENING_HOURS, or IDEMPOTENCY_KEY_REUSED for a key already used "
                    + "with a different body",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<BookingRequestResponse> submit(
            @Parameter(required = true, description = "A client-generated id, such as a UUID, "
                    + "created before the first send and reused on every retry of that booking; "
                    + "at most 255 characters")
            // Optional to Spring only, so the service answers a missing key with its own 400.
            @RequestHeader(name = IdempotencyHeaders.KEY, required = false)
            String idempotencyKey,
            @Valid @RequestBody ReservationRequest request) {
        BookingRequestResult result = service.submit(idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(result.booking().id()).toUri();
        if (result.replayed()) {
            return ResponseEntity.ok().location(location)
                    .header(IdempotencyHeaders.REPLAYED, IdempotencyHeaders.REPLAYED_VALUE)
                    .body(result.booking());
        }
        return ResponseEntity.created(location).body(result.booking());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read a booking request and its current outcome")
    @ApiResponse(responseCode = "200", description = "The booking request as it is now")
    @ApiResponse(responseCode = "400",
            description = "A path id that is not a number, named in fields",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No booking request with that id",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public BookingRequestResponse get(@PathVariable Long id) {
        return service.get(id);
    }
}
