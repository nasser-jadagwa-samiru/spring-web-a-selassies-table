# Test note

```bash
mvn test
```

123 tests in 15 classes, all passing. They run against the real Spring context through MockMvc, so each test covers the controller, service, repository and error handler together. The two starter classes, `ReservationApiTest` and `TableApiTest`, are unchanged and still pass.

## What is covered

| Class | Tests | What it proves |
| --- | --- | --- |
| `ReservationApiTest` (starter) | 8 | The original reservation contract still holds. |
| `TableApiTest` (starter) | 5 | The original table contract still holds. |
| `BookingRequestApiTest` | 18 | Happy path: 201, `Location`, the body, reading it back, the reservation visible at the old endpoint, and history recording where it came from. Every error: missing or blank key, invalid fields, field errors before a missing key, unknown table, unknown booking request, party too large, booking in the past, both edges of opening hours (12:00 and 20:00 accepted, 11:30 and 20:30 refused), and a taken table. |
| `BookingRequestRetryTest` | 8 | **Retry safety.** The same key twice gives 200 with the same booking, `Location` and `Idempotency-Replayed`, and **no second reservation**. A key reused for a different booking gives 422 and changes nothing. A late retry after a cancel shows `CANCELLED` and does not revive the booking. A late retry after an update shows the new values. A refused request can be corrected and resent with the same key. A key exactly 24 hours old still replays; one second older is treated as new. |
| `ConcurrentBookingRequestTest` | 3 | 8 requests released at the same instant, 50 rounds each. Same key: exactly one 201 and seven 200s, on the new endpoint and on the old `POST`. Different keys for one slot: exactly one 201 and seven 409s. |
| `ConcurrentReservationTest` | 1 | The same race on the old `POST /api/reservations`: 100 rounds of 8 threads leave exactly one booking per slot. |
| `ReservationIdempotencyApiTest` | 9 | The optional key on the old `POST`: 201 with a key, 200 with the same reservation and headers on a retry, 422 for a different body, 410 for a retry after a cancel (nothing revived), 400 for a blank key, a refused request corrected with the same key, the old rules kept (a past date at 23:00 accepted), history recording the old endpoint, and a key shared with `/api/booking-requests`. |
| `ReservationRulesApiTest` | 14 | The overlap rule at the minute: 17:01, 19:00 and 20:59 clash with a 19:00 sitting; 17:00 and 21:00 do not. A refused booking is not stored. A sitting past midnight, a freed slot after a cancel, seats, and `PUT` onto a taken slot, within its own sitting, and onto a table too small. Existing 400 and 404 bodies gain no `code`. |
| `ReservationCancellationTest` | 5 | `DELETE` keeps the record as `CANCELLED`, hides it from the list and from `GET`, refuses `PUT` on it, and refuses a second cancel. |
| `TableChangeApiTest` | 6 | A table with an upcoming booking cannot be deleted (409), but one with only past or cancelled bookings can. Its seats cannot drop below an upcoming party (409), but can drop to exactly that party, and it can be renamed. |
| `ReservationHistoryApiTest` | 6 | Created, updated and cancelled events with `before` and `after`, oldest first, history kept after a cancel, empty history for seeded reservations, 404 for an id that never existed. |
| `AlternativesApiTest` | 9 | Suggested times nearest first, other tables that fit, same area first, a taken table left out, no time before opening, no time already passed, a moved booking not blocking its own suggestions, no alternatives on a past day, and no `alternatives` field on other errors. |
| `MalformedInputApiTest` | 6 | A value that cannot be read (`"25:99"`, `"three"`), a body that is not JSON, a missing body, a bad `?date=` and a non-numeric id all get the `ApiError` shape, naming the field where there is one. |
| `IdempotencyKeyCleanupTest` | 2 | The hourly cleanup removes a key older than a day and keeps a younger one. |
| `OpenApiContractTest` | 23 | The published spec lists exactly the statuses each of the 13 operations returns, marks `Idempotency-Key` required on booking requests and optional on the old `POST`, documents the `ApiError` shape and the replay headers, and matches the committed [openapi.json](openapi.json). |

### How the tests were checked

- **Test-first.** From the history increment on, each test was run and seen to fail for the expected reason before the code was written. The first increment (cancel keeps the record) was written code-first.
- **The concurrency tests catch a missing lock.** With the lock taken out of the code, they failed: duplicate bookings on the old endpoint without a key, and a retry answered with 409 "table taken" for the diner's own booking when a key was sent (on the new endpoint, and in 22 of 50 rounds on the old one). With the lock back, they pass.
- **The answers are chosen to tell right from wrong.** For example, without the past-time filter the alternatives would offer 12:00 where the test expects 17:00, and sorting tables by id instead of area would give `[1, 2, 4]` instead of `[2, 1, 4]`.
- **Time is fixed.** Tests that depend on "now" use a `TestClock` set to 2026-12-18 10:00 UTC, so the booking dates never drift into the past, and the 24-hour expiry is tested to the second.

## What is not covered

- **Coverage is not measured.** No coverage tool (such as JaCoCo) is set up, so there is no statement or branch percentage.
- **The concurrency tests can only fail, never prove.** Passing 50 or 100 rounds makes a race unlikely, not impossible. Their value is that they demonstrably fail without the lock.
- **The hourly schedule itself.** The cleanup method is tested by calling it directly; that Spring actually runs it every hour is not tested.
- **Other configuration values.** Sitting length, opening hours and key lifetime are tested only with their defaults (2 hours, 12:00–20:00, 24 hours).
- **Time zones.** The clock is UTC, which is also the restaurant's local time in Accra. A restaurant in another zone is not handled or tested.
- **The format of the key.** Any non-blank string is accepted as an `Idempotency-Key`; there is no length limit, and none is tested.
- **Load.** One lock serialises every write. That is correct for one restaurant on one server, but its throughput under heavy load is not measured.
- **What is outside the lab's scope** (see [DESIGN.md §11](../DESIGN.md#11-known-limitations)): authentication, persistence across restarts and several server instances. None of these is handled, so none is tested.
