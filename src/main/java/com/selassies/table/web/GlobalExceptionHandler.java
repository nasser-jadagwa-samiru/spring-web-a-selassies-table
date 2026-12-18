package com.selassies.table.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.selassies.table.dto.AlternativesResponse;
import com.selassies.table.exception.BookingRefusedException;
import com.selassies.table.exception.BookingRuleViolationException;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.IdempotencyKeyMissingException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.ReservationCancelledException;
import com.selassies.table.exception.TableInUseException;
import com.selassies.table.exception.TableTakenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String INVALID_REQUEST = "Invalid request";
    private static final String NOT_JSON = "Request body is missing or is not valid JSON";
    private static final String WRONG_FORMAT = "has a value of the wrong type or format";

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
        return build(HttpStatus.BAD_REQUEST, INVALID_REQUEST, fields);
    }

    // A value that cannot be read, such as "time": "25:99", is reported like any other bad field.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException ex) {
        return badField(ex)
                .map(field -> build(HttpStatus.BAD_REQUEST, INVALID_REQUEST,
                        Map.of(field, WRONG_FORMAT)))
                .orElseGet(() -> build(HttpStatus.BAD_REQUEST, NOT_JSON, Map.of()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> wrongType(MethodArgumentTypeMismatchException ex) {
        return build(HttpStatus.BAD_REQUEST, INVALID_REQUEST, Map.of(ex.getName(), WRONG_FORMAT));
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

    @ExceptionHandler(TableInUseException.class)
    public ResponseEntity<ApiError> tableInUse(TableInUseException ex) {
        return refuse(HttpStatus.CONFLICT, ex);
    }

    @ExceptionHandler(ReservationCancelledException.class)
    public ResponseEntity<ApiError> reservationCancelled(ReservationCancelledException ex) {
        return refuse(HttpStatus.GONE, ex);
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

    // Empty when the body is missing or is not JSON at all, so there is no field to name.
    private static Optional<String> badField(HttpMessageNotReadableException ex) {
        if (!(ex.getCause() instanceof JacksonException jackson)) {
            return Optional.empty();
        }
        String path = jackson.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("."));
        return path.isEmpty() ? Optional.empty() : Optional.of(path);
    }

    private ResponseEntity<ApiError> respond(HttpStatus status, ApiError body) {
        return ResponseEntity.status(status).body(body);
    }
}
