# Initial implementation tasks

Implement the six diagrams in this folder in reviewable changes: application flows
against interfaces first, then infrastructure adapters. Checked tasks describe
implemented scope; remaining system verification is tracked in T22 and T29–T32.
Task IDs are stable; T16 (index rebuild) was removed from scope.

## Git and review workflow

- Present each task's changes and relevant check results for review.
- Wait for explicit approval before committing; include the task ID and update its
  checkbox. Keep unrelated changes separate. Push only when requested.

## Essentials

- **Stack:** Java 27, Gradle Kotlin DSL/wrapper, Spring Boot, Spotless, PostgreSQL,
  Flyway and jOOQ.
- **Schema:** Flyway SQL is authoritative. Generate jOOQ types under `build/` from
  an isolated, freshly migrated PostgreSQL database before compilation. Keep
  generated types inside persistence adapters and outside Spotless/manual edits.
- **Boundaries:** plain Java flows use repository interfaces, `TransactionalExecutor`
  and `Clock`. Keep HTTP, Kafka delivery policy, scheduling and Spring transactions
  in entrypoints/adapters/wiring. Introduce abstractions and dependencies as needed.
- **Runtime:** one application serves HTTP, consumes events and expires holds.
  Compose provides persistent single-node infrastructure; `run-local.sh` runs the
  application through Gradle and starts Connect after migrations.
- **Rules:** one item and at most one active reservation per listing; 15-minute
  holds; buyer-only cancellation; seller edits only when available, including after
  expiring an old hold. Completion accepts the matching active hold even past its
  deadline. Payment confirmation and its trigger are assumed; no payment consumer,
  completion endpoint, accounts or waiting lists are in scope.
- **Consistency:** PostgreSQL owns state. Listing changes and append-only outbox
  events commit together; search is eventually consistent. HTTP reservation writes
  use version checks; update, cancellation, completion and batch expiry use locks.
- **Contracts:** outbox `event_type` identifies the versioned topic. Compatible
  changes keep the topic; breaking changes use a new one. Preserve the original
  topic in failure records and direct retries. Listing versions prevent stale
  indexing; events have no separate schema-version field.

## 1. Foundation

- [x] **T01 — Bootstrap the application.** Configure Java 27, Gradle and Spring Boot.
- [x] **T02 — Configure Spotless.** Add formatting and build checks.
- [x] **T03 — Define domain and event types.** Model listings, reservations and
  states; events carry identity, listing version and a full search snapshot.
- [x] **T04 — Define transaction and time boundaries.** Use `TransactionalExecutor`
  and `Clock` without database or Spring dependencies in flows.

## 2. Application flows against interfaces

Verify decisions, transaction boundaries and call order with mocks/test doubles.
Verify database locking and rollback separately in integration tests.

- [x] **T05 — Create listings.** Insert the listing and initial outbox event atomically.
- [x] **T06 — Read listings.** Read authoritative details or report not found.
- [x] **T07 — Update listings.** Lock, check seller and availability, expire an old
  hold if needed, then update fields/version and append events atomically.
- [x] **T08 — Reserve listings.** HTTP uses `ReserveListingV2`: read availability,
  conditionally update the expected version, and insert a 15-minute hold and event
  atomically. Return an existing unexpired hold to its buyer without extending it;
  replace expired holds atomically with expiry and reservation events. Competing
  version changes return conflict. The original locking `ReserveListing` remains.
- [x] **T09 — Cancel reservations.** Lock and verify the current hold and buyer;
  cancel and release atomically. For an expired hold, commit expiry/release before
  reporting conflict. Never cancel a replacement hold.
- [x] **T10 — Complete sales.** Given listing/reservation IDs and assumed payment
  confirmation, lock and verify the matching active hold, then complete it, sell
  the listing and append an event atomically, regardless of its deadline.
- [x] **T11 — Expire reservations.** Process one bounded skip-locked batch in a
  transaction, locking listing/reservation pairs and rechecking expiry with `Clock`
  after locking. Roll back the whole batch on failure. Incoming reserve, update and
  cancel operations also handle expired holds; completion follows T10.
- [x] **T12 — Implement autocomplete.** Query available title prefixes without typo
  correction through the search interface; validate requests at HTTP entrypoints.
- [x] **T13 — Implement fuzzy search.** Rank available title/description matches with
  typo tolerance. Share `SearchListings` and its `Type` enum with autocomplete;
  retain separate endpoints and repository methods.
- [x] **T14 — Implement event consumption.** `IndexListingChangedEvent` applies
  versioned snapshots through the search interface. Applied, duplicate and older
  events succeed; indexing failures propagate.
- [x] **T15 — Define failure and retry flows.** Generic `RecordFailedEvent<T>` stores
  the event, original topic and error. `RetryFailedEvent` directly invokes a supplied
  processor once, returns its outcome or propagates failure, retains the record and
  does not republish. Kafka delivery policy belongs to T27.

## 3. Adapters and integrations

- [x] **T17 — Add HTTP adapters.** Expose listing create/read/update, reservation
  create/cancel, autocomplete and fuzzy search. Writes use the trusted UUID
  `X-User-Id` header without authentication; missing/malformed required headers
  return 400. Read/search need no identity. Validate bodies, paths and queries at
  entrypoints; centralize error mapping in `GlobalExceptionHandler`.
  Search queries are nonblank, at most 200 characters and stripped before use.
  Autocomplete limits are 1–10 (default 10); fuzzy limits are 1–100 (default 20).
  Controller integration tests use mocked flows; dedicated advice tests cover
  exception mappings. Serve the checked-in `openapi.yml` at `/openapi.yml` and
  locally packaged Swagger UI at `/swagger-ui.html`.
- [x] **T18 — Add PostgreSQL to Compose.** Configure persistent storage, health
  checks and logical replication for Debezium.
- [x] **T19 — Add Flyway migrations.** Define the ERD schema and constraints in
  `db/migration/V1__initial.sql`, including one active hold per listing. Put audit
  timestamps after primary keys; append-only outbox/failed events omit `updated_at`.
  Apply migrations before runtime database use and during isolated code generation.
- [x] **T20 — Generate jOOQ classes and implement repositories.** Generate from the
  migrated isolated database and implement listing, reservation, generic outbox and
  failure stores. Support row locks, version-checked listing updates and skip-locked
  expiry claims on both listing and reservation rows. Outbox aggregate IDs have no
  listing foreign key. Failure inserts generate IDs/timestamps and join the caller's
  transaction when present.
- [x] **T21 — Wire transaction adapters.** Share one Spring transaction across jOOQ
  writes; use the application clock after locking in lock-based expiry flows.
- [ ] **T22 — Finish database guarantee tests.** Existing tests cover transaction
  commit/rollback, listing locks, the active-hold constraint and skip-locked claims;
  E2E tests cover competing buyers and expired-hold replacement. Still verify
  cancellation/completion/expiry races, disjoint concurrent expiry batches,
  concurrently superseded holds and whole-batch rollback on a later expiry failure.
- [x] **T23 — Add Kafka to Compose.** Configure persistent single-node KRaft and
  initialize `listing-changed.v1` and Connect internal topics.
- [x] **T24 — Add Debezium/Kafka Connect.** Register the outbox connector, route by
  versioned `event_type` and key by listing ID. E2E tests exercise delivery; explicit
  commit-only and restart-recovery verification remains under T29.
- [x] **T25 — Add Elasticsearch and its mapping.** Configure persistent Compose
  storage, health checks and index initialization for prefix/fuzzy queries.
- [x] **T26 — Implement Elasticsearch adapters.** Use the Java client with bounded
  requests, availability filtering and external-version indexing. Return partial
  matches on query timeouts/shard failures; `SearchListings` logs WARN and returns
  only projection arrays, including empty partial results. Transport and total
  search failures propagate.
- [x] **T27 — Add Kafka listener adapters.** Forward typed listing events without
  duplicate DTO validation; scope deserialization to the listing listener factory.
  A shared error handler retries `RetryableException` with configurable count/delay;
  permanent/unexpected failures go directly to generic `FailedEventRecoverer`.
  Record through a single auto-commit INSERT without an explicit transaction wrapper
  or DLT. Advance offsets only after processing or durable recording succeeds;
  recording failures remain recoverable. Embedded Kafka tests mock indexing and
  recording to verify forwarding, retries and recovery.
- [x] **T28 — Wire background expiration.** Schedule one bounded batch per fixed
  delay with a positive configurable size and a disable switch. Log progress,
  possible backlog and failures; allow later runs after failure. Verify wiring,
  validation, delegation and recovery without external services.

## 4. Full-system verification and performance

- [ ] **T29 — Finish end-to-end recovery tests.** Existing E2E tests cover listing
  create/update and search sync, competing reservations, same-buyer retries,
  expired-hold replacement, cancellation and scheduled expiry. Still cover sale
  completion, dependency outages/restarts, commit-only outbox delivery, recovery
  convergence and reservation decisions from stale search results.
- [ ] **T30 — Finish the Compose experience.** `run-local.sh` starts infrastructure,
  runs the app through Gradle and enables Connect after migrations; README covers
  local startup, tests and configuration. Still containerize the app, support
  `docker compose up --build -d`, and add a smoke script and recovery instructions.
- [ ] **T31 — Finish repeatable load tests.** The opt-in Gatling
  [reservation contention scenario](../../src/gatling/java/com/onurkayabasi/listingservice/ReservationContentionSimulation.java)
  uses fresh listings, competing HTTP buyers, one-winner checks and HTML reports.
  Still add representative search data/workloads, commit-to-search freshness
  measurements and a recorded local baseline.
- [ ] **T32 — Evaluate and tune capacity.** Run the agreed workload on suitable
  hardware, tune measured bottlenecks and record results/limitations. Keep diagrams
  aligned with implementation decisions.

## Final acceptance

- Flows are testable without infrastructure; protocol/framework concerns stay in
  entrypoints, adapters and wiring.
- Compose starts the complete system and restarts preserve data.
- Concurrent requests cannot allocate an item twice; state/outbox writes are atomic.
  Failures, duplicates and replay cannot regress indexed state.
- Search normally reflects commits within two seconds; stale results cannot bypass
  PostgreSQL reservation checks.
- Capacity target: **50,000 requests/second**, **80% autocomplete / 20% fuzzy search**,
  **10 million listings**, **p95 <=100 ms**, **p99 <=250 ms**. Report measurements;
  local Compose alone does not demonstrate this capacity.
- Clean builds generate jOOQ from isolated PostgreSQL using runtime Flyway migrations.
- Formatting and relevant tests pass; no unused dependencies remain.
