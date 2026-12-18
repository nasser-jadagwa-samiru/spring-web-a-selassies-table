# Reserve-a-Table: API Design Note

## 1. The problem in one line

`POST /api/reservations` today creates a new reservation every time it is called. A diner's app that times out and retries ends up with two bookings, and nothing stops two bookings for the same table and time. The booking app depends on that endpoint, so its contract is kept. The new feature is a separate resource. The old endpoints keep their request and response bodies, and their writes now refuse a clash or an oversized party and record history. The old `POST` also becomes retry-safe when the client sends the same key (§7).

## 2. Resource model

| Resource | What it is |
| --- | --- |
| **Booking request** | A diner asking for a table at a date and time for a party. The client creates it, and it can be read back at its own URI. A keyed `POST` to the old endpoint creates one too, so its key has something to point to (§7). Its `status` is the outcome: `CONFIRMED` (a reservation exists) or `CANCELLED` (that reservation was cancelled since). With the waitlist it gains `WAITLISTED`. |
| **Reservation** (existing) | The booking itself. It is the same reservation the existing endpoints serve. Internally it now has a `status` (`CONFIRMED`, `CANCELLED`) and a history of what happened to it. |
| **Idempotency record** (internal) | `Idempotency-Key → (the request as sent, booking request id, created at)`. A retry matches when every field of its body is equal to the stored request. It is never exposed. The server uses it to recognise a retry, and it is kept for 24 hours (§6). |

## 3. Endpoints

### 3a. New endpoints (what this feature adds)

| Verb | URI | Purpose |
| --- | --- | --- |
| POST | `/api/booking-requests` | Reserve a table, safe to retry |
| GET | `/api/booking-requests/{id}` | The booking request and its current outcome |
| GET | `/api/reservations/{id}/history` | Every event on a reservation (created, updated, cancelled) |

### 3b. Existing endpoints

| Verb | URI |
| --- | --- |
| GET / POST | `/api/tables` |
| GET / PUT / DELETE | `/api/tables/{id}` |
| GET / POST | `/api/reservations` |
| GET / PUT / DELETE | `/api/reservations/{id}` |

Their request and response bodies stay as they are. What changes for them is explained in §7.

**Request:** `POST /api/booking-requests` with header `Idempotency-Key: <client-generated UUID>`
```json
{ "tableId": 3, "date": "2026-12-24", "time": "19:30", "partySize": 3,
  "guestName": "Yaa Boateng", "phone": "0209988776" }
```

**Success response:** `201 Created`, `Location: http://localhost:8080/api/booking-requests/1`
```json
{ "id": 1, "status": "CONFIRMED", "reservationId": 3, "tableId": 3,
  "date": "2026-12-24", "time": "19:30:00", "endsAt": "21:30:00", "partySize": 3,
  "guestName": "Yaa Boateng", "phone": "0209988776" }
```
Times come back as `HH:mm:ss`, the format the existing endpoints already use; requests may send `HH:mm`. `GET /api/booking-requests/1` returns this same body. The booking fields always show the reservation as it is **now**, so after an update or a cancel they show the new values or `"status": "CANCELLED"`. The reservation itself is still at `GET /api/reservations/3`, with the existing response body unchanged.

## 4. Status codes

Errors use the existing `ApiError` shape (`timestamp, status, error, message, fields`). Two optional fields are added, and both are left out of the JSON when they are not set, so existing 400 and 404 bodies keep exactly the fields they have today:
- `code`: set only where the status alone does not say what went wrong: the two key 400s, the 409s, the 410 and the 422s.
- `alternatives`: set only on a `TABLE_TAKEN` 409 (§8), and always present there, even when both of its lists are empty.

| Situation | Status | `code` | Why this status |
| --- | --- | --- | --- |
| Booking created | **201** + `Location` | — | A new resource now exists. |
| Same key, same body (a retry) | **200** + `Location` + `Idempotency-Replayed: true` | — | Nothing new was created. Returns the booking request's current state. |
| `Idempotency-Key` header missing or blank | **400** | `IDEMPOTENCY_KEY_MISSING` | The request is malformed. Retry safety is required on this endpoint. |
| `Idempotency-Key` longer than 255 characters (on either endpoint) | **400** | `IDEMPOTENCY_KEY_TOO_LONG` | Malformed input (§5). |
| A value over its limit: a date without a four-digit year, more than 20 seats, text too long | **400** | — (`fields` names each bad field) | Malformed input (§5). Applies to the existing endpoints too. |
| Invalid fields (missing date, party size 0, …) or a value that cannot be read (`"time": "25:99"`, `"partySize": "three"`) | **400** | — (`fields` names each bad field) | Malformed input. The same body the existing endpoints return today. |
| Body missing or not JSON | **400** | — (`message` says so; no field to name) | Malformed input. |
| A path id or `?date=` filter in the wrong format (`/abc`) | **400** | — (`fields` names the parameter) | Malformed input. Applies to the existing endpoints too; before, these 400s did not use the `ApiError` shape. |
| Table or booking request does not exist | **404** | — | Unknown resource. Matches the existing endpoints. |
| Party larger than the table's `seats` | **422** | `PARTY_TOO_LARGE` | Every field is valid, but the request is impossible for this table. Retrying will never succeed, and it isn't a clash with another booking, so 409 is wrong. |
| Date and time already in the past | **422** | `BOOKING_IN_PAST` | Same reasoning: well-formed, but impossible. |
| Start time outside opening hours | **422** | `OUTSIDE_OPENING_HOURS` | Same reasoning. |
| Same key, different body | **422** | `IDEMPOTENCY_KEY_REUSED` | The key belongs to a different request. This is a client bug, not a state conflict. Same convention as the IETF Idempotency-Key draft. |
| Table already booked for an overlapping time | **409** | `TABLE_TAKEN` | Clashes with the current state of the table's bookings. The body suggests alternatives (§8). |
| Deleting a table, or lowering its seats, while upcoming bookings need it | **409** | `TABLE_HAS_BOOKINGS`, `SEATS_BELOW_BOOKED_PARTY` | Clashes with the current bookings, and becomes possible once they are moved or cancelled (§7). |
| Old `POST` only: a retry with a key whose reservation was cancelled since | **410** | `RESERVATION_CANCELLED` | The old response has no `status` field, so a 200 would look like a live booking. 410 says the booking existed and is gone (§7). |

If the body is invalid **and** the key is missing, the field errors are reported first (400 with `fields`), because the body is validated before the request reaches the service.

The rule throughout: **400** means "fix how you wrote the request", **422** means "the request is understood but can never succeed as asked", and **409** means "it clashes with what is booked right now".

## 5. Rules

- **Overlap.** A sitting lasts a fixed duration (assumption: **2 hours**, set in `application.properties`). A booking clashes with an existing `CONFIRMED` booking on the same table when `newStart < existingEnd && existingStart < newEnd`, comparing full date and time, so a late sitting that runs past midnight is still caught. So 18:00 and 19:59 clash, and 18:00 and 20:00 don't. Cancelled bookings never clash. When a reservation is updated, it is not compared with itself.
- **Seats.** `partySize <= table.seats`.
- **Opening hours.** Assumption: bookings must start between **12:00 and 20:00** inclusive, so the last sitting ends at 22:00. Also configurable.
- **Not in the past.** The date and time must be later than now.
- **IDs are never reused.** A cancelled reservation keeps its id forever, so a disputed booking can always be traced.
- **Input limits.** Assumptions, set as constants in the request DTOs, that stop absurd input on every endpoint:
  - a date has a four-digit year, from 0001-01-01 to 9999-12-31 (JSON can carry years such as +999999999, which Java reads but cannot add a sitting to);
  - a table seats at most 20, and its label and area are at most 50 characters;
  - a guest name is at most 100 characters and a phone number at most 20;
  - an `Idempotency-Key` is at most 255 characters.

  The party size has no limit of its own, because it is always checked against the table's seats.

The overlap and seat rules are checked on every write, old endpoints included (§7). Opening hours and past dates are checked on the new endpoint only.

## 6. Same request twice: the exact behaviour

The diner taps "Book". The app generates key `K` **before** the first send and reuses it for every retry of that booking.

| Step | What happens | State afterwards |
| --- | --- | --- |
| 1. First POST with `K` | Body valid → key present → key unseen → not in the past, within opening hours → table exists, seats, overlap → save reservation 3, booking request 1, the key record `K → (request, 1)` and a `CREATED` history event. **201**. | Reservation 3 `CONFIRMED`. One key record. |
| The response is lost (timeout) | — | Unchanged |
| 2. Retry POST with `K`, same body | Key seen, body matches → return booking request 1 as it is now. **200**. No checks re-run, nothing saved. | **Unchanged: still one reservation.** |
| 3. POST with `K`, different body | Key seen, body differs → **422** `IDEMPOTENCY_KEY_REUSED`. | Unchanged |
| 4. A different diner, key `L`, same table and time | Key unseen → overlap with reservation 3 → **409** `TABLE_TAKEN`. Key `L` is **not** recorded. | Unchanged |
| 5. Reservation 3 is cancelled, then a late retry with `K` | Key seen, body matches → **200** with `"status": "CANCELLED"`. A replay only reads, so it can never bring a cancelled booking back. | Reservation 3 stays `CANCELLED`. |

**Why a key and not just the overlap check?** On step 2 the overlap check alone would answer **409 "table taken"**. The diner would be told someone else has the table when they are the one who booked it. The key lets the server recognise its own booking and give it back.

**Why the current state and not a copy of the first answer?** If the booking was cancelled or moved since, the app should show that, not a stale "confirmed".

**Only successful requests keep their key.** Every check runs before anything is saved, so a request refused with 400, 404, 409 or 422 records nothing, and the client can correct it and send it again with the same key. The key record is saved last, after the reservation and the booking request. There is no transaction: with in-memory maps nothing after the checks is expected to fail, but with a database these three saves would belong in one transaction.

**Key lifetime: 24 hours.** A lookup ignores records older than 24 hours (time comes from an injected `Clock`, so tests can move it forward), and a scheduled job removes them every hour. A retry after expiry is treated as a new request. If the booking still exists, that new request gets **409** for its own slot. Apps retry within seconds or minutes, so this is acceptable, and it is listed in §11. The booking request itself is never removed; only the key record expires.

**One lock for every reservation write and table change.** The same lock is taken by the new POST (key lookup, checks, save), the old POST, PUT and DELETE, and by changing or deleting a table. Adding a table takes no lock, because a new table cannot strand a booking. Cancelling frees a slot and an update can take one, so they must not interleave with a create. Results:
- **Two requests with the same key at the same instant:** one creates (201). The other waits, then sees the key and replays (200). Exactly one reservation.
- **Two different keys for the same slot:** exactly one 201. The other gets 409.

Reads don't take the lock.

## 7. Existing endpoints and history

The bodies of the existing endpoints don't change. Their writes now go through the same service and lock as the new endpoint, so they write history and can no longer double-book:

| Endpoint | Behaviour now |
| --- | --- |
| `POST /api/reservations` | As before, but a clash returns **409** `TABLE_TAKEN` instead of creating a second booking, and a party larger than the table returns **422** `PARTY_TOO_LARGE`. It also accepts an optional `Idempotency-Key`, described below. |
| `PUT /api/reservations/{id}` | As before, but moving a booking onto a taken slot returns **409**, and onto a table too small for the party returns **422**. A cancelled id returns **404**, so an update can never bring a cancelled booking back. |
| `DELETE /api/reservations/{id}` | Still **204**, but it sets `status = CANCELLED` instead of erasing the record. Deleting an already-cancelled id returns 404, as deleting twice does today. |
| `GET /api/reservations`, `GET /api/reservations/{id}` | A cancelled reservation is left out of the list and returns 404, exactly as a deleted one does today. |
| `DELETE /api/tables/{id}` | Still **204**, unless the table has an upcoming confirmed booking: then **409** `TABLE_HAS_BOOKINGS`, so bookings are never stranded on a table that no longer exists. Past and cancelled bookings do not block it. |
| `PUT /api/tables/{id}` | As before, but lowering `seats` below an upcoming booking's party returns **409** `SEATS_BELOW_BOOKED_PARTY`. Renaming, or lowering to exactly the largest party, still works. |

The 409 and 422 on the old POST and PUT, and the 409 on table changes, are a deliberate change: refusing a double booking, an overfilled table or a stranded booking is better than storing one silently. None of the existing tests books a taken slot, seats more people than a table holds, or changes a table with upcoming bookings, so they all still pass. Table changes take the same write lock as bookings, so a booking cannot land on a table in the moment it is deleted.

Opening hours and past dates are **not** added to the old endpoints. The existing tests book fixed dates (24 December 2026), so a past-date check would make them fail once that date passes.

**An optional key on the old `POST`.** Without the header, the endpoint behaves as the table above describes and a retry is not recognised, so clients that send no key see no change. With it, the endpoint is retry-safe through the same key store, lock and 24-hour lifetime as `/api/booking-requests`. Keys are shared between the two endpoints, so one key means one booking, whichever endpoint it reaches. Its rules stay the old endpoint's: no opening-hours or past-date checks.

| Old `POST` with `Idempotency-Key: K` | Result |
| --- | --- |
| First request | **201** + `Location: /api/reservations/{id}`, the existing body. History records `via: "POST /api/reservations"`. |
| Retry, same body | **200** + the same `Location` + `Idempotency-Replayed: true`, the same reservation. Nothing new is created. |
| Same key, different body | **422** `IDEMPOTENCY_KEY_REUSED` |
| Retry after the reservation was cancelled | **410** `RESERVATION_CANCELLED`. The new endpoint answers 200 with `"status": "CANCELLED"`, but the old body has no `status` field, so a 200 would look like a live booking. Nothing is recreated. |
| Header sent but blank | **400** `IDEMPOTENCY_KEY_MISSING`. A blank key is a client bug; ignoring it would leave the client thinking it is protected when it is not. |

**History.** Every create, update and cancel, through either endpoint, appends an event. `GET /api/reservations/{id}/history` returns them oldest first. It works for cancelled reservations and returns 404 only for an id that never existed. The two reservations seeded at startup start with an empty history, because no request created them.
```json
[ { "action": "CREATED",   "at": "2026-12-20T14:03:11Z", "via": "POST /api/booking-requests",
    "before": null,
    "after":  { "status": "CONFIRMED", "tableId": 3, "date": "2026-12-24", "time": "19:30:00",
                "partySize": 3, "guestName": "Yaa Boateng", "phone": "0209988776" } },
  { "action": "CANCELLED", "at": "2026-12-21T09:40:02Z", "via": "DELETE /api/reservations/3",
    "before": { "status": "CONFIRMED", "...": "..." },
    "after":  { "status": "CANCELLED", "...": "..." } } ]
```

## 8. Improvement beyond the brief: alternatives on a 409

When a table is taken, the 409 body also says what *is* free. Example: table 3 is booked 19:00–21:00 on 24 December, and a diner asks for table 3 at 19:30 for 3 people:
```json
{ "status": 409, "code": "TABLE_TAKEN", "message": "Table 3 is booked 19:00–21:00",
  "alternatives": {
    "sameTable": ["17:00:00", "16:30:00", "16:00:00"],
    "sameTime":  [ { "tableId": 2, "seats": 4, "area": "Main floor" },
                   { "tableId": 4, "seats": 6, "area": "Terrace" } ] } }
```
Trimmed for space: the full body also has `timestamp`, `error` and `fields`, as every `ApiError` does.
- **sameTable:** step outwards from the requested time in 30-minute steps, on the same day only, and return up to 3 times, nearest first, when this table is free for a full sitting. On a tie the earlier time comes first.
- **sameTime:** up to 3 other tables that are free at the requested time and have enough seats, same `area` first. Table 1 is left out above because it has 2 seats. If the requested start is itself in the past or outside opening hours, `sameTime` is empty.
- A 409 from the old `POST` and `PUT /api/reservations` carries the same alternatives. When a booking is being moved, its own current sitting does not count as taken.
- Every alternative follows the booking-requests endpoint's rules, even on a 409 from the old endpoints: within opening hours (that is why 21:00, the first time after the booking ends, is not offered), not in the past, and free for a full 2-hour sitting.

**Value:** a "no" becomes "not then, but this works". The diner rebooks in one tap instead of leaving, and the restaurant keeps a booking it would otherwise lose. The body contains no other diners' names or phone numbers.

## 9. How the waitlist fits in later

- The client already creates a **booking request**, not a reservation. A request whose slot is full can end as `"status": "WAITLISTED"` with a `waitlistEntryId` instead of a 409. Same endpoint, same `Location: /api/booking-requests/{id}`, same idempotency key.
- Joining the waitlist is opt-in: an optional `"joinWaitlist": true` field in the request. Without it a full slot still returns 409 with alternatives, so clients written before the waitlist behave exactly as they do now.
- The key record points to the booking request, and the booking request points to a reservation **or** a waitlist entry. Retry safety works for both without changes.
- The 409 `alternatives` list is the natural place to offer "or join the waitlist".
- Cancelling is already a recorded status change taken under the lock, not a delete. That is the event a waitlist listens to so it can offer the freed table to the next diner.

## 10. Where the logic lives

- `BookingRequestController` (new, thin): reads the header and body and maps the result to 201 or 200 with headers.
- `BookingRequestService` (new): the key lookup, replay and the booking request itself. The old `POST` uses the same path when it is sent a key, without the past-date and opening-hours checks.
- `IdempotencyKeys` (new): stores each key with its request, ignores keys older than 24 hours, and removes them every hour.
- `ReservationController` (existing): gains `GET /{id}/history`, and its `POST` reads the optional `Idempotency-Key` (201, or 200 with headers on a replay). Without the header the `POST` takes the same path as before; the other methods are unchanged.
- `GlobalExceptionHandler` (existing): gains handlers for 409, 410 and 422, for the missing key (400), and for input that cannot be read (400). Its existing 400 and 404 handlers keep their output.
- `BookingService` (new): every reservation write (create, update, cancel), under the write lock, with its history event.
- `BookingChecks` (new): every booking rule: table exists, seats, overlap (all writes), and past date and opening hours (booking requests only).
- `ReservationWriteLock` (new): the one lock that `BookingService`, `BookingRequestService` and `TableService` take. It is reentrant, so a booking request can hold it while it calls `BookingService`, which takes it again.
- `WriteOrigin` (new): the request each history event records in `via`, kept in one place.
- `ReservationHistoryService` (new): records and reads history events.
- `TableAvailability` (new): the overlap check, shared by booking and by the alternatives so the two can never disagree.
- `AlternativesFinder` (new): the free times and tables offered on a 409 (§8).
- `ReservationService` (existing): keeps its reads and passes its three writes to `BookingService`. A `POST` with a key goes to `BookingRequestService` instead, and a replay of a cancelled reservation becomes the 410.
- `TableService` (existing): its update and delete now refuse to strand upcoming bookings, under the same write lock.
- Repositories: `ReservationRepository`, `DiningTableRepository`, plus new `BookingRequestRepository`, `IdempotencyRepository` and `ReservationHistoryRepository`.

Everything uses constructor injection. Entities never leave the service layer; controllers only see DTOs.

## 11. Known limitations

### Outside this lab's scope

The brief asks to extend the starter, not to rebuild it, so these are left as the starter has them:

- **In memory.** The starter stores everything in memory. All data, history and keys included, is lost on restart, so "history is never lost" holds only while the app runs. A database is the next step.
- **One server only.** The write lock lives in one JVM. With a database and several instances, a transaction or a unique constraint would have to take its place.
- **No authentication.** Anyone can read any booking request or reservation history, including names and phone numbers. Production would need authentication, and history visible to staff only.

### Deliberate trade-offs

- **The key is optional on the old `POST`.** Without it, a retry of a request that succeeded still gets 409 for the diner's own booking, as in §6. Requiring it would break every client that sends no key, including the starter's tests. A client opts in by sending a key, or moves to `/api/booking-requests`.
- **The old endpoints don't check opening hours or past dates,** because their existing tests use fixed dates (§7).
- **A retry after 24 hours** is treated as a new request (§6). Apps retry within seconds or minutes, and the limit keeps the key store from growing forever.
- **One lock for every reservation write and table change.** Simple, and correct for one restaurant on one server, at the cost of throughput under heavy load.

## 12. Test plan

The existing `ReservationApiTest` and `TableApiTest` must pass unchanged.

| Area | Tests |
| --- | --- |
| Happy path | 201 with `Location` and body. `GET /api/booking-requests/{id}` returns the same body. The reservation appears at `GET /api/reservations/{id}`. |
| Errors | 400 missing or blank key. 400 with `fields` for invalid input and for values that cannot be read. 400 for a body that is not JSON. 404 unknown table. 404 unknown booking request. 422 party too large. 422 time in the past. 422 key reused with a different body. 409 with the alternatives from §8. |
| Retry | Same key twice → 200, same id, `Location` and `Idempotency-Replayed: true`, reservation count unchanged. Retry after a cancel → 200 `CANCELLED`, nothing recreated. Retry after a PUT → shows the new values. A refused request, then the corrected request with the same key → 201. Key older than 24 hours (moved `Clock`) → treated as new. |
| Concurrency | 8 requests at once with the same key → one 201, seven 200, one reservation, on the new endpoint and on the old `POST`. 8 requests at once with different keys for one slot → one 201, seven 409. Each runs 50 rounds, because a single race can pass by luck. |
| 2-hour edges | The seeded 19:00 booking on table 2: 17:00 and 21:00 → 201; 17:01, 19:00 and 20:59 → 409. Tested on the old endpoint, which has no opening hours, so 21:00 can be booked; both endpoints use the same overlap check. |
| Opening hours | 12:00 → 201, 11:30 → 422. 20:00 (last sitting) → 201, 20:30 → 422. No alternative outside hours. |
| Old endpoints | Old POST onto a taken slot → 409. Old POST with a party too large → 422. PUT onto a taken slot → 409. PUT onto a table too small → 422. PUT within the booking's own slot → 200. PUT on a cancelled id → 404. DELETE then GET → 404, while history still shows `CANCELLED`. |
| Key on the old `POST` | With a key → 201. Retry → 200 with `Location`, `Idempotency-Replayed: true`, one reservation. Different body → 422. Retry after a cancel → 410, nothing recreated. Blank key → 400. A refused request, then the corrected one with the same key → 201. Past date and 23:00 still accepted. History records the old endpoint. A key first used on `/api/booking-requests` → 200 with the same reservation. |
| History | Create, update, then cancel → three events, oldest first. Each kind of event is checked for its `action`, `at`, `via`, `before` and `after`. |
| Table changes | Delete or shrink a table with an upcoming booking → 409. Delete with only past or cancelled bookings → 204. Shrink to exactly the largest party, or rename → 200. Change or delete a table that does not exist → 404. |
| Input limits | Each limit on both sides of its edge (§5). The extreme dates that used to end in a 500 → 400. A key of 256 characters → 400 on both endpoints. |
| Bodies unchanged | Existing 400 and 404 bodies have no `code` or `alternatives` field. |

Every test whose result depends on the current time fixes the `Clock` to 2026-12-18 10:00 UTC, so its booking dates never drift into the past and start failing.

`mvn verify` measures coverage with JaCoCo and fails below 100% line and branch coverage. What the tests cover, and what they do not, is in [docs/TESTING.md](docs/TESTING.md).
