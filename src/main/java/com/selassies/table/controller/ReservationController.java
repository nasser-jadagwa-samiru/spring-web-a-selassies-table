package com.selassies.table.controller;

import com.selassies.table.dto.ReservationEventResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReservationResult;
import com.selassies.table.service.ReservationService;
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
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "Reservations", description = "The original reservation endpoints, kept for the "
        + "existing booking app. Writes share the table, seat and overlap checks of booking "
        + "requests, but not their opening-hours and past-date checks.")
public class ReservationController {

    private static final String BAD_ID = "A path id that is not a number, named in fields";
    private static final String BAD_DATE = "A date filter that is not a valid YYYY-MM-DD date, "
            + "named in fields";
    private static final String BAD_BODY = "Invalid or unreadable fields, named in fields; or a "
            + "body that is not JSON";
    private static final String BAD_ID_OR_BODY = "A path id that is not a number, invalid or "
            + "unreadable fields, or a body that is not JSON; the bad id or field is named in "
            + "fields";

    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List reservations, optionally for one date; cancelled ones are left out")
    @ApiResponse(responseCode = "200", description = "The reservations")
    @ApiResponse(responseCode = "400", description = BAD_DATE,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public List<ReservationResponse> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date) {
        return service.list(date);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one reservation")
    @ApiResponse(responseCode = "200", description = "The reservation")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No reservation with that id, or it was cancelled",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public ReservationResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Every create, update and cancel of a reservation, oldest first",
            description = "Works for cancelled reservations too. Reservations seeded at startup "
                    + "start with an empty history.")
    @ApiResponse(responseCode = "200", description = "The events")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No reservation with that id ever existed",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public List<ReservationEventResponse> history(@PathVariable Long id) {
        return service.history(id);
    }

    @PostMapping
    @Operation(summary = "Make a reservation; retry-safe only when sent an Idempotency-Key",
            description = "Without the header a retry is not recognised: a retry after a lost "
                    + "response gets 409 for the diner's own booking. With it, a retry gets the "
                    + "same reservation back. Keys are shared with booking requests.")
    @ApiResponse(responseCode = "201", description = "Reservation created",
            headers = @Header(name = "Location", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "200",
            description = "A retry with the same key and body: nothing new was created",
            headers = {
                    @Header(name = "Location", schema = @Schema(type = "string")),
                    @Header(name = IdempotencyHeaders.REPLAYED,
                            description = "Always true on a retry",
                            schema = @Schema(type = "string"))})
    @ApiResponse(responseCode = "400",
            description = BAD_BODY + "; or IDEMPOTENCY_KEY_MISSING for a blank key, or "
                    + "IDEMPOTENCY_KEY_TOO_LONG for one over 255 characters",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "TABLE_TAKEN, with alternatives",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "410",
            description = "RESERVATION_CANCELLED: the key's reservation was cancelled since",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422",
            description = "PARTY_TOO_LARGE, or IDEMPOTENCY_KEY_REUSED for a different body",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ReservationResponse> create(
            @Parameter(description = "Optional. A unique value per booking, reused on retries. "
                    + "At most 255 characters. Sent blank, it is refused with 400 "
                    + "IDEMPOTENCY_KEY_MISSING.")
            @RequestHeader(name = IdempotencyHeaders.KEY, required = false)
            String idempotencyKey,
            @Valid @RequestBody ReservationRequest request) {
        if (idempotencyKey == null) {
            return created(service.create(request));
        }
        ReservationResult result = service.createOnce(idempotencyKey, request);
        if (!result.replayed()) {
            return created(result.reservation());
        }
        return ResponseEntity.ok().location(locationOf(result.reservation()))
                .header(IdempotencyHeaders.REPLAYED, IdempotencyHeaders.REPLAYED_VALUE)
                .body(result.reservation());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a reservation")
    @ApiResponse(responseCode = "200", description = "The changed reservation")
    @ApiResponse(responseCode = "400", description = BAD_ID_OR_BODY,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No such reservation (or it was cancelled), or no such table",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "TABLE_TAKEN, with alternatives",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "PARTY_TOO_LARGE",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public ReservationResponse update(@PathVariable Long id,
            @Valid @RequestBody ReservationRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Cancel a reservation",
            description = "The record is kept with status CANCELLED for its history, but these "
                    + "endpoints then treat it as gone.")
    @ApiResponse(responseCode = "204", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404",
            description = "No reservation with that id, or it was already cancelled",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<ReservationResponse> created(ReservationResponse reservation) {
        return ResponseEntity.created(locationOf(reservation)).body(reservation);
    }

    // Built from the collection path, so a replay points to the same place as the original 201.
    private static URI locationOf(ReservationResponse reservation) {
        return ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(reservation.id()).toUri();
    }
}
