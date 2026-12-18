package com.selassies.table.controller;

import com.selassies.table.dto.TableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.TableService;
import com.selassies.table.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/tables")
@Tag(name = "Tables")
public class TableController {

    private static final String BAD_ID = "A path id that is not a number, named in fields";
    private static final String BAD_BODY = "Invalid or unreadable fields, named in fields; or a "
            + "body that is not JSON";

    private final TableService service;

    public TableController(TableService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List the tables")
    @ApiResponse(responseCode = "200", description = "The tables")
    public List<TableResponse> list() { return service.list(); }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one table")
    @ApiResponse(responseCode = "200", description = "The table")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public TableResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping
    @Operation(summary = "Add a table")
    @ApiResponse(responseCode = "201", description = "Table created",
            headers = @Header(name = "Location", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "400", description = BAD_BODY,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<TableResponse> create(@Valid @RequestBody TableRequest request) {
        TableResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a table")
    @ApiResponse(responseCode = "200", description = "The changed table")
    @ApiResponse(responseCode = "400", description = BAD_BODY,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409",
            description = "SEATS_BELOW_BOOKED_PARTY: an upcoming booking has a larger party "
                    + "than the new seat count",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public TableResponse update(@PathVariable Long id, @Valid @RequestBody TableRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove a table")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "400", description = BAD_ID,
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No table with that id",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409",
            description = "TABLE_HAS_BOOKINGS: the table has upcoming bookings; move or cancel "
                    + "them first",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
