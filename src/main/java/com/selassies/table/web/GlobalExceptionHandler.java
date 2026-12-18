package com.selassies.table.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.selassies.table.dto.AlternativesResponse;
import com.selassies.table.exception.BookingRefusedException;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.IdempotencyKeyMissingException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableTakenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // code and alternatives are left out when empty, so the existing 400 and 404 bodies keep
    // exactly their fields.
    public record ApiError(Instant timestamp, int status, String error, String message,
                           Map<String, String> fields,
                           @JsonInclude(JsonInclude.Include.NON_NULL) ErrorCode code,
                           @JsonInclude(JsonInclude.Include.NON_NULL)
                           AlternativesResponse alternatives) {

        ApiError withAlternatives(AlternativesResponse suggested) {
            return new ApiError(timestamp, status, error, message, fields, code, suggested);
        }
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, "Invalid request", fields);
    }

    @ExceptionHandler(IdempotencyKeyMissingException.class)
    public ResponseEntity<ApiError> keyMissing(IdempotencyKeyMissingException ex) {
        return refuse(HttpStatus.BAD_REQUEST, ex);
    }

    @ExceptionHandler(TableTakenException.class)
    public ResponseEntity<ApiError> tableTaken(TableTakenException ex) {
        return respond(HttpStatus.CONFLICT,
                refusal(HttpStatus.CONFLICT, ex).withAlternatives(ex.getAlternatives()));
    }

    @ExceptionHandler(BookingRuleViolationException.class)
    public ResponseEntity<ApiError> ruleViolated(BookingRuleViolationException ex) {
        return refuse(HttpStatus.UNPROCESSABLE_CONTENT, ex);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, Map<String, String> fields) {
        return respond(status, new ApiError(Instant.now(), status.value(), status.getReasonPhrase(),
                message, fields, null, null));
    }

    private ResponseEntity<ApiError> refuse(HttpStatus status, BookingRefusedException ex) {
        return respond(status, refusal(status, ex));
    }

    private ApiError refusal(HttpStatus status, BookingRefusedException ex) {
        return new ApiError(Instant.now(), status.value(), status.getReasonPhrase(),
                ex.getMessage(), Map.of(), ex.getCode(), null);
    }

    private ResponseEntity<ApiError> respond(HttpStatus status, ApiError body) {
        return ResponseEntity.status(status).body(body);
    }
}
