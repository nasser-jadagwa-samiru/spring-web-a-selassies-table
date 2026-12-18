package com.selassies.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// The published spec must describe what the API really returns, error shapes included.
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiContractTest {

    private static final Path COMMITTED_SPEC = Path.of("docs", "openapi.json");
    private static final Path GENERATED_SPEC = Path.of("target", "openapi.json");
    private static final String BOOKING_REQUESTS = "$.paths['/api/booking-requests'].post";

    @Autowired
    private MockMvc mockMvc;

    private String spec;

    @BeforeEach
    void readSpec() throws Exception {
        spec = mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString();
    }

    static Stream<Arguments> operations() {
        return Stream.of(
                arguments("/api/booking-requests", "post",
                        List.of("200", "201", "400", "404", "409", "422")),
                arguments("/api/booking-requests/{id}", "get", List.of("200", "400", "404")),
                arguments("/api/reservations", "get", List.of("200", "400")),
                arguments("/api/reservations", "post",
                        List.of("200", "201", "400", "404", "409", "410", "422")),
                arguments("/api/reservations/{id}", "get", List.of("200", "400", "404")),
                arguments("/api/reservations/{id}", "put",
                        List.of("200", "400", "404", "409", "422")),
                arguments("/api/reservations/{id}", "delete", List.of("204", "400", "404")),
                arguments("/api/reservations/{id}/history", "get", List.of("200", "400", "404")),
                arguments("/api/tables", "get", List.of("200")),
                arguments("/api/tables", "post", List.of("201", "400")),
                arguments("/api/tables/{id}", "get", List.of("200", "400", "404")),
                arguments("/api/tables/{id}", "put", List.of("200", "400", "404", "409")),
                arguments("/api/tables/{id}", "delete", List.of("204", "400", "404", "409")));
    }

    @ParameterizedTest(name = "{1} {0} documents {2}")
    @MethodSource("operations")
    void documentsEveryStatusTheEndpointReturns(String path, String method, List<String> statuses) {
        Map<String, Object> responses =
                JsonPath.read(spec, "$.paths['" + path + "']." + method + ".responses");

        assertEquals(Set.copyOf(statuses), responses.keySet());
    }

    @Test
    void marksTheIdempotencyKeyAsRequired() {
        List<Boolean> required = JsonPath.read(spec,
                BOOKING_REQUESTS + ".parameters[?(@.name == 'Idempotency-Key')].required");

        assertEquals(List.of(true), required);
    }

    @Test
    void marksTheIdempotencyKeyAsOptionalOnTheOldEndpoint() {
        List<Boolean> required = JsonPath.read(spec, "$.paths['/api/reservations'].post"
                + ".parameters[?(@.name == 'Idempotency-Key')].required");

        assertEquals(List.of(false), required);
    }

    @Test
    void describesTheErrorShape() {
        Map<String, Object> properties =
                JsonPath.read(spec, "$.components.schemas.ApiError.properties");

        assertTrue(properties.keySet().containsAll(Set.of("timestamp", "status", "error", "message",
                "fields", "code", "alternatives")), properties.keySet().toString());
    }

    @ParameterizedTest(name = "{0} uses the error shape")
    @MethodSource("bookingRequestErrors")
    void pointsEachErrorAtTheErrorShape(String status) {
        String schema = JsonPath.read(spec, BOOKING_REQUESTS + ".responses['" + status
                + "'].content['application/json'].schema['$ref']");

        assertEquals("#/components/schemas/ApiError", schema);
    }

    static Stream<String> bookingRequestErrors() {
        return Stream.of("400", "404", "409", "422");
    }

    @Test
    void documentsWhereANewBookingCanBeRead() {
        Map<String, Object> headers =
                JsonPath.read(spec, BOOKING_REQUESTS + ".responses['201'].headers");

        assertTrue(headers.containsKey("Location"), headers.keySet().toString());
    }

    @Test
    void documentsTheHeadersOfAReplay() {
        Map<String, Object> headers =
                JsonPath.read(spec, BOOKING_REQUESTS + ".responses['200'].headers");

        assertTrue(headers.keySet().containsAll(Set.of("Location", "Idempotency-Replayed")),
                headers.keySet().toString());
    }

    // Also writes the generated spec to target/openapi.json, so when this fails the fix is to
    // copy that file over docs/openapi.json.
    @Test
    void keepsTheCommittedSpecInStepWithTheCode() throws Exception {
        Files.writeString(GENERATED_SPEC, spec);
        String committed = Files.exists(COMMITTED_SPEC) ? Files.readString(COMMITTED_SPEC) : "{}";

        Object generated = JsonPath.parse(spec).json();
        Object inRepository = JsonPath.parse(committed).json();

        assertEquals(generated, inRepository,
                "docs/openapi.json is out of date: copy target/openapi.json over it");
    }
}
