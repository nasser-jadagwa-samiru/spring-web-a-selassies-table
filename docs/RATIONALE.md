# Design rationale

The full contract is in [DESIGN.md](../DESIGN.md). This note explains why it is shaped that way.

## Keeping the create action safe under retry

The problem is a diner's app that times out and sends the same booking again. Four ways to handle it were considered:

| Option | Why not, or why |
| --- | --- |
| Rely on the overlap check alone | It does stop a second booking, but the retry is answered **409 "table taken"**. The diner is told someone else has the table when they are the one who booked it. |
| A token the server hands out first | Needs an extra round trip before every booking, and a lost response to *that* call has the same problem one step earlier. |
| `PUT /api/reservations/{client-chosen id}` | Idempotent by HTTP's own rules, but client-chosen ids would share a space with the server's existing numeric ids, and a `PUT` to a reservation cannot later end as a waitlist entry. |
| **A client-generated `Idempotency-Key` header** (chosen) | The app creates the key *before* the first send, so it still has it when the response is lost. The server remembers the key with the booking it created and gives that booking back on a retry. This is the pattern payment APIs use and the subject of an IETF draft. |

Details that make it hold up:

- **The key is required** on the new endpoint (400 without it). An optional key would leave the unsafe path open on the endpoint built to close it.
- **The key is optional on the old `POST /api/reservations`.** Requiring it there would break every client that sends none. A client that sends one gets the same protection through the same key store and lock, and keys are shared, so one key means one booking whichever endpoint it reaches.
- **The key lookup and the create run under one lock** that every reservation write shares. Without it, two copies of a request arriving together could both see the key as new. A test shows exactly that failure when the lock is removed: the second copy got 409 for the diner's own booking.
- **Only a successful booking stores its key.** A refused request leaves no trace, so the app can correct it and resend with the same key.
- **A retry returns the booking as it is now**, not a copy of the first answer. If it was cancelled or moved since, the app should show that, and a replay only reads, so it can never bring a cancelled booking back.
- **Keys last 24 hours.** Apps retry within seconds or minutes; a day is generous, and it bounds the memory used.

## Why each status code

| Status | When | Why this one |
| --- | --- | --- |
| **201** + `Location` | A booking is created | A new resource exists, and `Location` says where to read it. |
| **200** + `Idempotency-Replayed: true` | A retry | Nothing new was created, so 201 would be wrong. The header lets the app tell a replay from a first success if it cares. |
| **400** | Missing key, invalid or unreadable fields, body not JSON | The request is badly written. Fixing *how* it is written can make it succeed. |
| **404** | Unknown table, reservation or booking request | The thing named does not exist. Matches what the existing endpoints already return. |
| **410** | Old `POST` only: a retry whose reservation was cancelled since | The new endpoint can answer 200 with `"status": "CANCELLED"`, but the old response has no `status` field, so a 200 there would look like a live booking. 410 says the booking existed and is gone, and nothing is recreated. |
| **409** | The table is booked for an overlapping sitting | The request is fine, but it clashes with the *current state* of the bookings. It might succeed at another time or table, which is why the body suggests some. |
| **422** | Party too large, a key reused for a different body, and on the new endpoint a time in the past or outside opening hours | Well-formed, but it can **never** succeed as asked. Retrying unchanged will always fail, and it is not a clash with another booking, so 409 would mislead. |

The rule: **400** means "fix how you wrote it", **422** means "understood, but impossible as asked", **409** means "clashes with what is booked right now". Because one status can have several causes, errors carry a machine-readable `code` (for example `PARTY_TOO_LARGE`). It is left out where the status says enough, so the existing 400 and 404 bodies keep exactly the fields they had.

## Not breaking what already worked

- The new feature is a **new resource**, `/api/booking-requests`. The existing endpoints keep their request and response bodies, and the starter's tests pass unchanged.
- The old `POST` and `PUT` now refuse a double booking (409) and an overfilled table (422). That is a deliberate change: storing a double booking silently is worse for the business than refusing it. None of the existing tests books a taken slot or overfills a table.
- Deleting a table, or lowering its seats, is refused (409) while upcoming bookings need it. Before, the bookings were silently stranded on a table that no longer existed.
- `DELETE` still returns 204 and the reservation still disappears from `GET`, but the record is kept as `CANCELLED`. That is how "history is never lost" is met without changing what the booking app sees, for as long as the app runs: storage is in memory, as in the starter.
- Opening hours and past dates are **not** added to the old endpoints, because their existing tests use fixed dates and would start failing after them.
- The old `POST` accepts an optional `Idempotency-Key`. Without the header nothing about retries changes; the 410 and the replay 200 can only reach a client that sends one.

## How the waitlist fits in without a rewrite

The owner said a waitlist is coming. The design absorbs it because the client creates a **booking request**, not a reservation:

- A booking request already has an outcome (`status`). The waitlist adds one more value, `WAITLISTED`, pointing to a waitlist entry instead of a reservation. Same endpoint, same `Location`, same key.
- Retry safety needs no change: the key points to the booking request, whatever its outcome.
- Joining is opt-in (`"joinWaitlist": true`), so a full slot still answers 409 to clients that don't ask. Nothing that exists today changes behaviour.
- Cancelling is already a recorded status change taken under the write lock. That is exactly the moment a waitlist needs to offer the freed table to the next diner.
- The 409's `alternatives` list is the natural place to add "or join the waitlist".

## The improvement: alternatives on a 409

A bare "table taken" ends the conversation, and the diner may leave. The 409 now carries up to three free times at the same table (nearest first) and up to three other tables free at the requested time (same area first). The diner rebooks in one tap, and the restaurant keeps a booking it would otherwise lose.

The suggestions use **the same overlap check** as booking itself, so a suggested slot is never refused when the diner takes it (unless someone books it first). They follow the booking-requests endpoint's rules, even on a 409 from the old endpoints: within opening hours, not in the past, big enough for the party. They name no other diner. They are also the groundwork for the waitlist: when the list is empty, "join the waitlist" is the next offer.

## Trade-offs accepted

Left as the starter has them, because the brief asks to extend it, not rebuild it:

- **In-memory storage.** All data, history and keys included, is lost on restart. A database is the next step.
- **One server.** The write lock lives in one JVM; with several servers a transaction or a unique constraint would replace it.
- **No authentication.** Booking requests and history include names and phone numbers, so production would need access control.

Chosen on purpose:

- **One lock for every reservation write and table change.** Simple and correct for one restaurant on one server, at the cost of throughput under heavy load.
- **The key stays optional on the old `POST`.** A client that sends none still gets 409 when it retries a booking that succeeded. It no longer double-books, and the fix is in the client's hands: send a key, or move to the new endpoint.
- **Keys last 24 hours.** A retry after that is treated as a new request.
