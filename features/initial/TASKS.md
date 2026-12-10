# Initial implementation tasks

Implement the six diagrams in this folder through small, separately reviewable
changes. Each checkbox includes relevant tests. **Implement and review the flows
against abstractions first; add infrastructure adapters afterward.** Leave payload
details, library versions and tuning choices for implementation.

## Git and review workflow

- Initialize a Git repository in `listing-service-es` before implementation.
- Complete one task at a time, run relevant checks, and present its changes and
  results for review. Wait for explicit approval before committing that task.
- Make one commit per approved task, including its task ID in the commit message
  and marking its checkbox complete. Do not combine unrelated task changes.
- Include the existing diagrams and task plan in a separate initial documentation
  commit, also subject to approval. Do not push without a separate request.

## Essentials

- **Stack:** Java 27, Gradle wrapper, Spring Boot, Spotless, **Flyway migrations**
  and **jOOQ for PostgreSQL**.
- **Schema ownership:** versioned Flyway SQL migrations are the source of truth for
  the database schema. Generate jOOQ classes from a clean PostgreSQL database after
  applying those migrations; keep generation reproducible without a running
  application or access to a shared database.
- **Flow-first design:** domain models and application flows use plain Java and
  interfaces. Introduce each interface when needed; avoid speculative abstractions.
- **Persistence boundary:** a flow may call `ListingRepository.findByForUpdate`
  without implementing `ListingRepositoryJooqImpl` yet. Model transaction and time
  requirements explicitly so adapters can preserve atomicity and expiry behavior.
- **Transport boundary:** implement event handling without `@KafkaListener`, Kafka
  records or offset APIs. Add a thin Kafka adapter later. Keep Spring transaction,
  scheduling and HTTP concerns outside application flows as well.
- **Keep it lean:** one application contains the HTTP API, consumers and expiration
  worker. Add libraries only when needed and follow the supplied Java/test conventions.
  Generated jOOQ types stay inside persistence adapters.
- **Local setup:** Compose runs the application, PostgreSQL, Kafka, Elasticsearch
  and Debezium/Kafka Connect, using simple single-node services and persistent volumes.
- **Business rules:** one item per listing; only one active reservation; 15-minute
  holds; buyer cancellation; completion for a current active hold even after its
  deadline, assuming payment is confirmed when `CompleteSale` is triggered; owner edits only while
  available. Payment processing and the completion trigger are external assumptions;
  no payment event is consumed. External identities; no accounts or waiting lists.
- **Reliability:** PostgreSQL owns state. Every listing change and its append-only
  outbox event commit together. Search is eventually consistent.
- **Event contracts:** compatible changes stay in the same topic; breaking changes
  use a new topic. Store the versioned contract in the outbox's `event_type` for
  topic routing, and preserve the original topic in failure records and direct retry.
  Events carry no schema version field; listing versions protect against stale updates.

## 1. Foundation

- [x] **T01 — Bootstrap the application.** Set up Java 27, Gradle and Spring Boot;
  verify it builds and starts without external services.
- [x] **T02 — Configure Spotless.** Add formatting commands and build-time checks.
- [x] **T03 — Define domain and event types.** Model listings, reservations and
  states, plus an event carrying event identity and a dedicated payload containing
  listing identity, listing version and the full search document.
- [x] **T04 — Define transaction and time boundaries.** Make atomic operations and
  expiry decisions expressible without database or Spring implementations.

## 2. Application flows against interfaces

Use mocks or small test doubles; do not implement database, Kafka or Elasticsearch
adapters in this phase. Verify business decisions, transaction boundaries and call
ordering here. Real locking and rollback guarantees are verified during integration.

- [x] **T05 — Create listings.** Introduce repository/outbox interfaces as needed;
  save the listing and its initial event within one transaction boundary.
- [x] **T06 — Read listings.** Retrieve authoritative details through the repository
  interface and handle missing listings.
- [x] **T07 — Update listings.** Request a listing lock, verify seller/availability,
  update editable fields, increment version and append an event atomically.
- [x] **T08 — Reserve listings.** Express locking, availability checks, existing-holder
  retries and reservation creation through interfaces; keep state and event atomic.
- [x] **T09 — Cancel reservations.** Verify the buyer and release the listing without
  affecting another buyer's current hold.
- [x] **T10 — Complete sales.** Assume the flow is triggered with reservation and
  listing IDs after payment confirmation. Verify the current active hold regardless
  of its expiry deadline, then atomically mark the reservation completed and listing sold and append its
  event. No seller identity is required. The trigger is assumed; implementing a
  payment confirmation consumer is outside scope.
- [x] **T11 — Expire reservations.** Process a bounded skip-locked batch in one
  transaction without a scheduler. Lock eligible listing and active reservation
  pairs, and recheck expiry with the configured application clock after
  locking. Reuse expiry writes in incoming operations so delayed cleanup cannot
  block availability. Cancellation reports expiry after cleanup commits. Completion
  succeeds while the matching hold remains active, even after its deadline. Batch
  failures roll back all changes; real guarantees are tested in T22.
- [x] **T12 — Implement autocomplete.** Accept validated, bounded requests; ask a
  search repository interface for available listings matching title prefixes,
  without typo correction. Controller validation is deferred to T17.
- [x] **T13 — Implement fuzzy search.** Use the search interface for available
  listings matching titles/descriptions with typo tolerance and ranking. Share
  `SearchListings` with autocomplete, selecting behavior through its nested `Type`
  enum while retaining separate endpoints and repository methods.
- [x] **T14 — Implement event consumption.** Use `IndexListingChangedEvent` as the plain Java handler with
  `ListingSearchRepository` for versioned indexing; treat applied or duplicate/older
  results as successful completion and propagate indexing failures as exceptions.
- [x] **T15 — Define failure and retry flows.** Use generic `FailedEvent<T>` records
  and `RecordFailedEvent<T>` with a shared failure repository, backed by PostgreSQL
  in T19/T20 and shown in the ERD. Processing flows propagate every exception;
  the T27 Kafka error handler owns classification, retries and acknowledgment.
  It retries `RetryableException` up to a configurable limit, then records the
  failure. Permanent and unexpected processing exceptions are recorded immediately.
  Acknowledgment is allowed only after durable recording succeeds; recording
  failures prevent acknowledgment. Preserve original topic/contract
  identity. Retry selected failures directly through the shared processing
  operation, returning its outcome or propagating failure to the operator;
  retain the failure record and do not republish to Kafka.

## 3. Adapters and integrations

Add dependencies only as their adapters are implemented. Keep adapters thin and
reuse the application flows rather than duplicating business rules.

- [x] **T17 — Add HTTP adapters.** Expose listing create/read/update, reservation
  create/cancel and separate autocomplete/search endpoints, with caller identity,
  validation and consistent errors. The `CompleteSale` trigger is assumed, with no
  payment confirmation consumer or completion endpoint required.
  For operations requiring caller identity, read the user UUID from the custom
  `X-User-Id` HTTP header and pass it as the seller or buyer ID to the use case.
  Treat this header as the supplied identity without authentication or an HTTP
  authorization layer. Keep existing use-case ownership and buyer checks.
  Return HTTP 400 for a missing or malformed required user-ID header; read and
  search endpoints do not require it.
  Validate autocomplete inputs at the controller with Jakarta Bean Validation and
  `@Validated`: nonblank query of at most 200 characters, stripped before command
  conversion, and a result limit from 1 through 10 (default 10).
  Apply the same query validation to fuzzy search, with a result limit from 1
  through 100 (default 20).
  Centralize mapping of exceptions thrown by use cases to HTTP status codes and
  consistent error responses in a Spring `GlobalExceptionHandler` annotated with
  `@RestControllerAdvice`, using `@ExceptionHandler` methods. Keep HTTP concerns
  out of use cases and application exception types.
  Add a separate integration test class for each controller, covering every
  endpoint through the Spring HTTP stack with mocked use cases and no external
  services. Verify success statuses and response bodies, header-to-command identity
  mapping, missing and malformed headers, request-body/path/query validation,
  search defaults and bounds, and query stripping. Verify invalid requests are
  rejected before invoking use cases. Keep exception-mapping assertions in
  `GlobalExceptionHandlerIntegrationTest`, using a dedicated test controller to
  cover all mappings to HTTP statuses and error responses, including framework
  binding/validation failures and unmapped exceptions. Name tests
  `should_Return<HttpStatus>_When_<ExpectedCase>`.
  Expose Swagger UI at `/swagger-ui.html`, backed by a checked-in `openapi.yml`
  served at `/openapi.yml` as the API documentation source of truth. Document all
  operations, supplied identity headers, request constraints, response schemas and
  error contracts. Package UI assets locally and load the static contract without
  generating a second specification from annotations. Keep the contract aligned
  with HTTP changes.
- [x] **T18 — Add PostgreSQL to Compose.** Include persistence, health checks and
  logical replication support for Debezium.
- [x] **T19 — Add Flyway migrations.** Add versioned SQL migrations under
  `src/main/resources/db/migration` for the ERD tables and constraints, including
  one active reservation per listing and the generic `failed_events` store with
  its own UUID primary key, original contract topic, JSONB event payload and error
  diagnostic. Place `created_at` and `updated_at` immediately
  after each primary key, with no `updated_at` on the append-only outbox or
  failed-event store. Configure
  Flyway to apply migrations before database adapters are used, and verify migration
  application and validation against a clean PostgreSQL database.
- [x] **T20 — Generate jOOQ classes and implement repositories.** Add a repeatable
  Gradle workflow that provisions an isolated PostgreSQL database, applies the Flyway
  migrations from T19, and generates jOOQ classes from the resulting schema before
  Java compilation. Use the same migrations for runtime and code generation; write
  generated sources under the build directory and exclude them from manual edits
  and Spotless formatting. Verify generation from a clean checkout, then implement
  the listing, reservation, outbox and failed-event repository interfaces. The
  outbox accepts generic `OutboxEntry` metadata and payloads, with aggregate
  identity supplied by the caller rather than a listing foreign key. The
  failed-event adapter generates record IDs and creation timestamps, preserves the
  complete event and original contract topic, and uses the caller's transaction
  without creating an independent transaction.
  Include row locking and
  skip-locked expiration claims that lock both listing and reservation rows and
  exclude concurrently superseded holds.
- [x] **T21 — Wire transaction adapters.** Ensure jOOQ repository and outbox
  operations share one transaction and expiry reads the configured application
  clock after locking.
- [ ] **T22 — Verify database guarantees.** Test rollback, competing reservations and
  cancellation/completion/expiry races using real PostgreSQL connections. Verify
  disjoint skip-locked expiry batches, omission of concurrently superseded holds and
  whole-batch rollback when a later expiration fails.
- [x] **T23 — Add Kafka to Compose.** Use single-node KRaft mode, persistent storage,
  and initialization for `listing-changed.v1` and Connect internal topics.
- [x] **T24 — Add Debezium/Kafka Connect.** Automate outbox connector registration,
  route by the stored versioned event contract and key events by listing ID. Verify
  commit-only delivery and restart recovery.
- [x] **T25 — Add Elasticsearch and its mapping.** Configure Compose persistence,
  health checks and index initialization supporting prefix/fuzzy queries.
- [x] **T26 — Implement Elasticsearch adapters.** Implement search and versioned
  indexing interfaces; filter unavailable listings and prevent older events from
  overwriting newer documents. Choose a client library where it adds value; a custom
  HTTP client is not required. Keep client types behind the adapters and bound
  request time. Accept partial matches for autocomplete and fuzzy search on query
  timeouts or shard failures. The repository returns an incomplete indicator without
  logging; `SearchListings` logs WARN for incomplete execution and discards the
  indicator before returning matches to the controller. Both endpoints return
  projection arrays without exposing an incomplete indicator, including when
  partial matches are empty. Transport and total search failures
  still propagate.
- [x] **T27 — Add Kafka listener adapters.** Delegate listing changes directly to
  `IndexListingChangedEvent`. Consume internally produced `ListingChangedEvent`
  records directly, assuming valid payloads without duplicate DTO validation.
  Scope the event deserializer to the listing listener's container factory; do
  not configure a global default event type. Share the retry/error handler and
  `FailedEventRecoverer` across listener factories. Recover arbitrary payloads via
  `RecordFailedEvent<Object>` without requiring a shared event base type. Call
  recording directly; its single INSERT uses JDBC auto-commit without an explicit
  transaction wrapper.
  Persist processing failures only in `failed_events`; no DLT topic is
  required. Centralize delivery policy in a Kafka error handler, classifying
  underlying application exceptions inside framework delivery wrappers: retry
  `RetryableException` up to a configurable number of retries with a configurable
  delay, then invoke `RecordFailedEvent` if processing still fails. Record permanent
  and unexpected processing exceptions immediately, without processing retries.
  Acknowledge recovered messages only after durable failure recording; recording failures must prevent
  acknowledgment without log-only recovery or limits that silently skip records.
  Implement bounded retry delays, cancellation and safe offset acknowledgment.
  In the Kafka listener integration test, mock indexing and failure recording and
  verify only event forwarding, configured retry attempts, recording after retry
  exhaustion and immediate recording of non-retryable exceptions. Use an embedded
  Kafka broker without a database or exact-offset assertions. The `CompleteSale`
  trigger remains an assumption; no payment confirmation consumer is required.
- [x] **T28 — Wire background expiration.** Schedule one bounded
  `ExpireReservations` batch per run with a configurable positive batch size and
  fixed delay, and allow scheduling to be disabled. Keep scheduling outside the
  application flow and preserve its transaction and skip-locked behavior.
  Log batch progress, possible backlog and failures so stalled processing can be
  diagnosed. Failed runs must not prevent later scheduled attempts. Verify wiring,
  configuration validation, delegation and recovery without external services.

## 4. Full-system verification and performance

- [ ] **T29 — Verify end-to-end recovery.** Exercise all business flows, dependency
  outages and restarts. Confirm eventual index convergence and correct reservation
  decisions even when search results are stale.
- [ ] **T30 — Finish the Compose experience.** Containerize the application and wire
  configuration/readiness so `docker compose up --build -d` starts everything. Add a
  smoke script and concise run/test/recovery instructions.
- [ ] **T31 — Add repeatable load tests.** Generate representative data, measure
  latency and commit-to-search freshness, and establish a local baseline.
  The opt-in Gatling Java [reservation contention scenario](../../src/gatling/java/com/onurkayabasi/listingservice/ReservationContentionSimulation.java)
  measures competing buyers through HTTP with fresh listings, one-winner checks
  and built-in Gatling metrics and reports. Search workloads and freshness tests remain.
- [ ] **T32 — Evaluate and tune capacity.** Run the agreed workload on suitable
  hardware, tune measured bottlenecks in separate changes, and record results and
  limitations. Keep diagrams aligned with reviewed implementation decisions.

## Final acceptance

- Application flows are testable without PostgreSQL, Elasticsearch or Kafka;
  framework-specific concerns remain in adapters and wiring.
- The complete system starts through Compose and survives restart with data intact.
- Concurrent requests never allocate an item twice; state changes and events remain
  atomic. Failures, duplicates and replay do not regress indexed state.
- Search normally reflects commits within two seconds. Stale results cannot bypass
  PostgreSQL reservation checks.
- Capacity target: **50,000 total requests/second**, **80% autocomplete / 20% fuzzy
  search**, **10 million listings**, **p95 <=100 ms**, **p99 <=250 ms**. Report actual
  results; local Compose alone does not demonstrate this capacity.
- Flyway migrations define the schema, and a clean build can generate jOOQ classes
  from an isolated PostgreSQL database migrated with those same files.
- Formatting and relevant tests pass; no unused dependencies remain.
