# Selassie's Table: Reservations API

The **Spring Web Fundamentals** applied lab. The starter was a working, layered Spring Boot API (Spring Boot 4.1, JDK 21) for listing tables and managing reservations, storing data in memory. This repository extends it with a **retry-safe way to reserve a table**, without breaking the endpoints the booking app already uses.

## What was added

- **`POST /api/booking-requests`:** reserve a table with an `Idempotency-Key` header. A retried request returns the original booking (200) instead of creating a second one.
- **Clear refusals:** 409 when the table is taken, 422 when the request can never succeed (party too large; and on the new endpoint, a time in the past or outside opening hours), 400 for malformed input, all in one error shape with the bad field named.
- **History is kept:** cancelling keeps the record as `CANCELLED`, and every create, update and cancel is recorded at `GET /api/reservations/{id}/history`. Storage is in memory, as in the starter, so history lasts while the app runs.
- **The old endpoints can no longer double-book**, and their request and response bodies are unchanged. The old `POST` also accepts an optional `Idempotency-Key` and is retry-safe when sent one.
- **Tables cannot be deleted or shrunk out from under upcoming bookings** (409).
- **Improvement beyond the brief:** a 409 suggests free times at the same table and other free tables at the same time.

## Documents

| Document | What it covers |
| --- | --- |
| [DESIGN.md](DESIGN.md) | The API design note: resource model, URIs, status codes, and exactly what happens when the same request arrives twice. |
| [docs/RATIONALE.md](docs/RATIONALE.md) | Why this retry-safety mechanism and these status codes, and how the design takes on the coming waitlist. |
| [docs/TESTING.md](docs/TESTING.md) | What the 146 tests cover, and what they do not. |
| [docs/openapi.json](docs/openapi.json) | The OpenAPI spec, error shapes included. A test keeps it identical to what the code generates. |

## Running it

Needs JDK 21 and Maven.

```bash
mvn spring-boot:run      # starts the API on http://localhost:8080
mvn verify               # runs all 146 tests; fails below 100% line and branch coverage
```

While it runs, the API description is at `http://localhost:8080/swagger-ui.html` and the raw spec at `http://localhost:8080/v3/api-docs`.

Business rules that are assumptions to confirm with the owner are set in `src/main/resources/application.properties`: a sitting lasts 2 hours, bookings through `/api/booking-requests` start between 12:00 and 20:00, and a retry key is recognised for 24 hours.

## Try the retry safety

```bash
# Book table 3. Send the same command twice: the second answer is 200 with the same booking.
curl -i -X POST http://localhost:8080/api/booking-requests \
  -H "Content-Type: application/json" -H "Idempotency-Key: 6f1c2a9e-booking-1" \
  -d '{"tableId":3,"date":"2027-01-15","time":"19:30","partySize":3,"guestName":"Yaa Boateng","phone":"0209988776"}'
```

## The endpoints

| Method | Path | What it does |
| --- | --- | --- |
| POST | `/api/booking-requests` | **New.** Reserve a table, safe to retry (requires `Idempotency-Key`) |
| GET | `/api/booking-requests/{id}` | **New.** A booking request and its current outcome |
| GET | `/api/reservations/{id}/history` | **New.** Every create, update and cancel of a reservation |
| GET | `/api/tables` | List the tables |
| GET | `/api/tables/{id}` | Fetch one table |
| POST | `/api/tables` | Add a table |
| PUT | `/api/tables/{id}` | Change a table (cannot drop below a booked party) |
| DELETE | `/api/tables/{id}` | Remove a table (refused while it has upcoming bookings) |
| GET | `/api/reservations` | List reservations (optional `?date=YYYY-MM-DD`) |
| GET | `/api/reservations/{id}` | Fetch one reservation |
| POST | `/api/reservations` | Make a reservation (now refuses a clash or an oversized party; retry-safe with an optional `Idempotency-Key`) |
| PUT | `/api/reservations/{id}` | Change a reservation (same rules) |
| DELETE | `/api/reservations/{id}` | Cancel a reservation (the record is kept for its history) |
