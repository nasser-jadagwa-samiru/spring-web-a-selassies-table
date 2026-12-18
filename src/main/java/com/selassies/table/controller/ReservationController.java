package com.selassies.table.controller;

import com.selassies.table.dto.ReservationEventResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.service.ReservationService;
import com.selassies.table.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "Reservations", description = "The original reservation endpoints, kept for the "
        + "existing booking app. Writes follow the same booking rules as booking requests.")
public class ReservationController {

    private static final String BAD_ID = "A path id or date filter that is not in a valid format, "
            + "named in fields";
    private static final String BAD_BODY = "Invalid or unreadable fields, named in fields; or a "
            + "body that is not JSON";

    private final ReservationService service;

    public ReservationController(ReservationService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List reservations, optionally for one date; cancelled ones are left out")
    @ApiResponse(responseCode = "200", description = "The reservations")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public List<ReservationResponse> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.list(date);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one reservation")
    @ApiResponse(responseCode = "200", description = "The reservation")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No reservation with that id, or it was cancelled",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ReservationResponse get(@PathVariable Long id) { return service.get(id); }

    @GetMapping("/{id}/history")
    @Operation(summary = "Every create, update and cancel of a reservation, oldest first",
            description = "Works for cancelled reservations too. Reservations seeded at startup "
                    + "start with an empty history.")
    @ApiResponse(responseCode = "200", description = "The events")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No reservation with that id ever existed",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public List<ReservationEventResponse> history(@PathVariable Long id) {
        return service.history(id);
    }

    @PostMapping
    @Operation(summary = "Make a reservation (not retry-safe: use booking requests for that)")
    @ApiResponse(responseCode = "201", description = "Reservation created",
            headers = @Header(name = "Location", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "400", description = BAD_BODY,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "TABLE_TAKEN, with alternatives",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "PARTY_TOO_LARGE",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody ReservationRequest request) {
        ReservationResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a reservation")
    @ApiResponse(responseCode = "200", description = "The changed reservation")
    @ApiResponse(responseCode = "400", description = BAD_BODY,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No such reservation (or it was cancelled), or no such table",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "TABLE_TAKEN, with alternatives",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "PARTY_TOO_LARGE",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ReservationResponse update(@PathVariable Long id, @Valid @RequestBody ReservationRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Cancel a reservation",
            description = "The record is kept with status CANCELLED for its history, but these "
                    + "endpoints then treat it as gone.")
    @ApiResponse(responseCode = "204", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No reservation with that id, or it was already cancelled",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
