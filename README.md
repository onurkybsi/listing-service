# Listing service

Java 27 and Spring Boot application. This bootstrap starts without PostgreSQL,
Kafka or Elasticsearch. Service adapters and the HTTP API will be added in later tasks.

Install JDK 27 and make it discoverable by Gradle. No system Gradle installation is
required; the wrapper downloads its pinned distribution on first use.

Build and run the startup test:

```sh
./gradlew clean build
```

Apply formatting:

```sh
./gradlew spotlessApply
```

Check formatting without changing files:

```sh
./gradlew spotlessCheck
```

Use spaces with a default indentation size of two. The local VS Code workspace
settings disable indentation detection so existing file contents do not override
that default.

Spotless formats Java sources with google-java-format's two-space Google style,
including import cleanup, and Gradle Kotlin scripts with ktfmt's Google style.
It also removes trailing whitespace and ensures a final newline in Gradle
properties and the version catalog. Formatting checks run automatically as part
of `check` and `build`.

Start the application:

```sh
./gradlew bootRun
```

Or run the executable archive with Java 27:

```sh
java -jar build/libs/listing-service-es-0.0.1-SNAPSHOT.jar
```

The bootstrap logs `Started ListingServiceApplication` and exits normally because
no HTTP server or background worker has been added yet.

Domain records assume semantically valid input; entrypoints validate DTOs with
Jakarta Bean Validation before conversion, without repeating validation in the
records. The entrypoint adapters will be added in later tasks. Listing, search
projection and event payload `price` values use the currency's minor unit (for
example cents for EUR or yen for JPY).

`ListingChangedEvent` carries an event ID, occurrence time and a
dedicated `Payload` record nested in the same file. The payload contains the
listing's `id`, `version`, `title`, `description`, `price`, `currency` and `status`,
including unavailable states so indexing can replace stale availability. It covers
the full search document while allowing the event contract to evolve independently
of both `Listing` and `ListingSearchProjection`.
Adapters derive the outbox aggregate ID and version, Kafka key and indexing version
from the payload's `id` and `version`.
The event factory uses the listing's `updatedAt` as `occurredAt`. Both mapping
factories copy the minor-unit price and currency without conversion or rounding.

Compatible event contract changes stay in the same Kafka topic. Breaking changes
use a new topic, for example `listing-changed.v2`. The outbox's `event_type` retains
the versioned contract used for topic routing. Dead-letter records and replay must
preserve the original topic to identify the contract. The event has no schema
version field; the payload's `version` tracks listing revisions for stale-update
protection.

Application flows use `TransactionRunner.execute` to keep repository changes and
outbox inserts in one atomic operation. Its synchronous callback runs once; its
result is returned after commit, and failures propagate with rollback on callback
failure. Callbacks must not contain nontransactional side effects or nested
transaction-boundary calls. Database implementations arrive in T21; these
interfaces alone do not provide locking or rollback.

`CreateListing.execute(Command)` creates an `AVAILABLE` listing at version `1`.
The command carries the authenticated seller identity and validated listing fields;
the result contains the committed listing snapshot. Inside one transaction callback,
the flow reads time, generates a listing ID, inserts through `ListingRepository.insert`,
then inserts a `ListingChangedEvent` with a separate generated event ID through
`OutboxRepository.insert`. The creation, update and event occurrence timestamps share that
time read. Prices and currencies pass through unchanged. Any failure propagates to
the transaction boundary; the result is returned only after successful commit.
The outbox adapter will store `listing-changed.v1` as the event contract for routing.
These ports and the use case live under `com.onurkayabasi.listingservice` and reuse
the existing domain and transaction/time types. Infrastructure and HTTP wiring
remain later tasks.

`ReadListing.execute(Command)` retrieves the authoritative listing through
`ListingRepository.findBy(id)`, including reserved or sold listings. Missing
listings raise `NotFoundException`; reads do not lock or change state.

`UpdateListing.execute(Command)` locks through `ListingRepository.findByForUpdate(id)`
inside one transaction, then checks seller ownership and `AVAILABLE` status.
Missing listings, other callers and unavailable listings raise
`NotFoundException`, `ForbiddenException` and
`ConflictException`, respectively. After those checks, the flow reads
time and replaces title, description, minor-unit price and currency, preserving
identity, seller, creation time and status. It increments the version (rejecting
overflow), sets `updatedAt`, calls `ListingRepository.update`, and inserts a fresh
snapshot event through `OutboxRepository.insert` before returning after commit.
Releasing expired reservations during incoming operations is added in T11;
currently persisted `RESERVED` listings are rejected by updates.
Application exceptions carry descriptive messages without protocol-specific error
representations; entrypoints will map them to their protocol when implemented.

`ReserveListing.execute(Command)` locks the listing, reads authoritative time,
and creates an `ACTIVE` reservation with a 15-minute hold when the listing is
`AVAILABLE`. The authenticated buyer identity comes from the entrypoint. In one
transaction it inserts through `ReservationRepository.insert`, changes the listing
to `RESERVED` with an incremented version and updated timestamp, and inserts a
snapshot event. The result contains the committed reservation and its expiry.
Missing listings raise `NotFoundException`; unavailable listings raise
`ConflictException`.

For a `RESERVED` listing, `ReservationRepository.findActiveBy(listingId)` returns its
persisted `ACTIVE` hold, including one whose expiry has passed. A retry by that
hold's buyer strictly before expiry returns the original reservation without
extending it, changing the listing or inserting another event. Other buyers and
retries at or after expiry raise `ConflictException`. A `RESERVED` listing without
an active hold violates the state invariant and raises `IllegalStateException`.
The flow switches on listing status and delegates creation, retries and sold-listing
rejection to separate private methods. T11 will add release of expired holds before
reservation decisions.
The repository interface requires the caller to hold the listing lock in the
same transaction; real locking, rollback and uniqueness enforcement arrive with
the persistence adapters and database integration tests.

`CancelReservation.execute(Command)` targets a reservation ID and listing ID,
with buyer identity supplied by the authenticated entrypoint. In one transaction
it locks the listing, requires `RESERVED` status, reads its current `ACTIVE` hold,
and checks the requested reservation ID and buyer before reading authoritative
time and requiring the hold to be unexpired. A stale reservation ID raises
`NotFoundException`, even when the newer hold belongs to the same buyer; an
incorrect buyer raises `ForbiddenException`. Listings that are not reserved and
holds at or after expiry raise `ConflictException`. A missing listing raises
`NotFoundException`; a reserved listing without an active hold raises
`IllegalStateException`.

Successful cancellation updates the hold to `CANCELLED`, changes the listing to
`AVAILABLE` at its next version, and inserts a snapshot event atomically. Both
updated timestamps and the event occurrence time use the same post-lock time;
the hold's original creation, reservation and expiry times remain unchanged.
The result contains the cancelled reservation after commit. Rejected requests
perform no writes and cannot release a newer hold. Expired-hold release remains
part of T11.

`Listing.reserve(now)` transitions `AVAILABLE` to `RESERVED`, and
`Listing.release(now)` transitions `RESERVED` to `AVAILABLE`. Each returns a new
snapshot with an incremented version and `updatedAt` set to the supplied time,
preserving all other fields. Invalid source states raise `IllegalStateException`;
version overflow raises `ArithmeticException`. Reservation and cancellation flows
use these methods after their business checks and supply authoritative post-lock
time. Transaction, authorization, expiry and event persistence remain in the flows.

`Reservation.cancel(now)` transitions an `ACTIVE` hold to `CANCELLED` and sets
`updatedAt`, preserving its identities, creation time, reservation time and expiry.
Other source statuses raise `IllegalStateException`. The cancellation flow checks
buyer authorization and expiry before calling this method, and persists the new
snapshot together with the released listing and event.

`CompleteSale.execute(Command)` targets a reservation ID and listing ID, with
seller identity supplied by the authenticated entrypoint. In one transaction it
locks the listing, verifies seller ownership before `RESERVED` status, reads its
current `ACTIVE` hold through `ReservationRepository.findActiveBy(listingId)`,
and checks the requested reservation ID. Only then does it read authoritative
time and require the hold to be strictly unexpired. Missing listings or stale
reservation IDs raise `NotFoundException`, other callers raise
`ForbiddenException`, and unreserved listings or expired holds raise
`ConflictException`. A reserved listing without an active hold raises
`IllegalStateException`. Rejected requests perform no writes.

Successful completion uses `Listing.sell(now)` to create a `SOLD` revision and
`Reservation.complete(now)` to create a `COMPLETED` snapshot. These methods require
`RESERVED` and `ACTIVE` source states, respectively, and reject other states with
`IllegalStateException`. The listing version increments with overflow protection;
other listing fields and original hold times and identities are preserved. The
flow updates the reservation and listing, then inserts the listing snapshot event,
all in the same transaction. Both updated timestamps and event occurrence time
share the post-lock time. The result contains the completed reservation after
commit. Completion at or after expiry fails; shared expiry handling arrives in T11.

`TimeSource.now()` supplies authoritative time inside that transaction. For an
existing listing, acquire its lock before reading time and rechecking reservation
state. The PostgreSQL adapter must read current wall-clock time on the same
connection, rather than transaction-start time, since lock waits can cross expiry.
`Reservation.hasExpiredAt(now)` returns true at or after `expiresAt`, regardless
of persisted status; flows must also check status and caller authorization.

The implementation plan and architecture diagrams are in [features/initial](features/initial/TASKS.md).
