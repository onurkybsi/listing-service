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

- **Stack:** Java 27, Gradle wrapper, Spring Boot, Spotless and **jOOQ for PostgreSQL**.
- **Flow-first design:** domain models and application flows use plain Java and
  interfaces. Introduce each interface when needed; avoid speculative abstractions.
- **Persistence boundary:** a flow may call `ListingRepository.findByForUpdate`
  without implementing `ListingRepositoryJooqImpl` yet. Model transaction and time
  requirements explicitly so adapters can preserve atomicity and expiry behavior.
- **Transport boundary:** implement event handling without `@KafkaListener`, Kafka
  records or offset APIs. Add a thin Kafka adapter later. Keep Spring transaction,
  scheduling and HTTP concerns outside application flows as well.
- **Keep it lean:** one application contains the HTTP API, consumer and expiration
  worker. Add libraries only when needed and follow the supplied Java/test conventions.
  Generated jOOQ types stay inside persistence adapters.
- **Local setup:** Compose runs the application, PostgreSQL, Kafka, Elasticsearch
  and Debezium/Kafka Connect, using simple single-node services and persistent volumes.
- **Business rules:** one item per listing; only one active reservation; 15-minute
  holds; buyer cancellation; seller completion before expiry; owner edits only while
  available. External identities; no accounts, payments or waiting lists.
- **Reliability:** PostgreSQL owns state. Every listing change and its append-only
  outbox event commit together. Search is eventually consistent.
- **Event contracts:** compatible changes stay in the same topic; breaking changes
  use a new topic. Store the versioned contract in the outbox's `event_type` for
  topic routing, and preserve the original topic in dead-letter records and replay.
  Events carry no schema version field; listing versions protect against stale updates.

## 1. Foundation

- [x] **T01 — Bootstrap the application.** Set up Java 27, Gradle and Spring Boot;
  verify it builds and starts without external services.
- [x] **T02 — Configure Spotless.** Add formatting commands and build-time checks.
- [x] **T03 — Define domain and event types.** Model listings, reservations and
  states, plus an event carrying event identity and a dedicated payload containing
  listing identity, listing version and the full search document.
- [ ] **T04 — Define transaction and time boundaries.** Make atomic operations and
  expiry decisions expressible without database or Spring implementations.

## 2. Application flows against interfaces

Use mocks or small test doubles; do not implement database, Kafka or Elasticsearch
adapters in this phase. Verify business decisions, transaction boundaries and call
ordering here. Real locking and rollback guarantees are verified during integration.

- [ ] **T05 — Create listings.** Introduce repository/outbox interfaces as needed;
  save the listing and its initial event within one transaction boundary.
- [ ] **T06 — Read listings.** Retrieve authoritative details through the repository
  interface and handle missing listings.
- [ ] **T07 — Update listings.** Request a listing lock, verify seller/availability,
  update editable fields, increment version and append an event atomically.
- [ ] **T08 — Reserve listings.** Express locking, availability checks, existing-holder
  retries and reservation creation through interfaces; keep state and event atomic.
- [ ] **T09 — Cancel reservations.** Verify the buyer and release the listing without
  affecting another buyer's current hold.
- [ ] **T10 — Complete sales.** Verify the seller and unexpired hold before marking
  the reservation completed and listing sold.
- [ ] **T11 — Expire holds.** Implement expiry and candidate processing without a
  scheduler. Reuse expiry handling in incoming operations so delayed cleanup cannot
  block availability.
- [ ] **T12 — Implement autocomplete.** Validate and bound requests; ask a search
  interface for available listings matching title prefixes, without typo correction.
- [ ] **T13 — Implement fuzzy search.** Use the search interface for available
  listings matching titles/descriptions with typo tolerance and ranking.
- [ ] **T14 — Implement event consumption.** Add a plain Java handler using an index
  interface; distinguish applied, duplicate/older, retryable and permanent outcomes.
- [ ] **T15 — Define failure and replay flows.** Express retry/dead-letter handling
  and replay through interfaces. Require durable failure recording before an event
  can be considered handled; preserve original topic/contract identity for replay
  and leave Kafka acknowledgment to its adapter.
- [ ] **T16 — Define index rebuild orchestration.** Express authoritative backfill,
  concurrent-change capture and safe cutover through interfaces, without implementing
  PostgreSQL scans, Kafka subscriptions or Elasticsearch alias operations yet.

## 3. Adapters and integrations

Add dependencies only as their adapters are implemented. Keep adapters thin and
reuse the application flows rather than duplicating business rules.

- [ ] **T17 — Add HTTP adapters.** Expose listing/reservation operations and separate
  autocomplete/search endpoints, with caller identity, validation and consistent errors.
- [ ] **T18 — Add PostgreSQL to Compose.** Include persistence, health checks and
  logical replication support for Debezium.
- [ ] **T19 — Add database migrations.** Create the ERD tables and constraints,
  including one active reservation per listing and no outbox `updated_at`.
- [ ] **T20 — Implement jOOQ repositories.** Configure schema-based code generation
  and implement the listing, reservation and outbox interfaces, including row locking.
- [ ] **T21 — Wire transaction and time adapters.** Ensure jOOQ repository and outbox
  operations share one transaction and expiry uses database time after locking.
- [ ] **T22 — Verify database guarantees.** Test rollback, competing reservations and
  cancellation/completion/expiry races using real PostgreSQL connections.
- [ ] **T23 — Add Kafka to Compose.** Use single-node KRaft mode, persistent storage,
  and initialization for event and dead-letter topics.
- [ ] **T24 — Add Debezium/Kafka Connect.** Automate outbox connector registration,
  route by the stored versioned event contract and key events by listing ID. Verify
  commit-only delivery and restart recovery.
- [ ] **T25 — Add Elasticsearch and its mapping.** Configure Compose persistence,
  health checks and index initialization supporting prefix/fuzzy queries.
- [ ] **T26 — Implement Elasticsearch adapters.** Implement search and versioned
  indexing interfaces; filter unavailable listings and prevent older events from
  overwriting newer documents. Choose a client library where it adds value; a custom
  HTTP client is not required. Keep client types behind the adapters and bound
  request time and concurrent work.
- [ ] **T27 — Add the Kafka listener adapter.** Delegate to the plain Java handler;
  implement retries, durable dead-letter publication and safe offset acknowledgment.
  Verify crash/rebalance recovery and duplicate/out-of-order delivery.
- [ ] **T28 — Wire background and operator adapters.** Add expiration scheduling,
  dead-letter replay and index rebuild commands. Verify rebuilds during concurrent
  writes and expose enough logging to diagnose stalled processing.

## 4. Full-system verification and performance

- [ ] **T29 — Verify end-to-end recovery.** Exercise all business flows, dependency
  outages and restarts. Confirm eventual index convergence and correct reservation
  decisions even when search results are stale.
- [ ] **T30 — Finish the Compose experience.** Containerize the application and wire
  configuration/readiness so `docker compose up --build -d` starts everything. Add a
  smoke script and concise run/test/recovery instructions.
- [ ] **T31 — Add repeatable load tests.** Generate representative data, measure
  latency and commit-to-search freshness, and establish a local baseline.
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
- Formatting and relevant tests pass; no unused dependencies remain.
