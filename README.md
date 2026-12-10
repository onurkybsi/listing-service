# Listing service

Java 27 and Spring Boot application. Application flows through T11 are implemented
against interfaces, autocomplete (T12) and fuzzy search (T13) use a search repository
port, and event consumption (T14) writes versioned snapshots through the same
repository port. Failure handling and direct retry (T15) use plain Java flows.
Spring MVC HTTP adapters (T17) expose listing, reservation and search operations.
PostgreSQL Compose setup (T18) and Flyway schema migrations (T19) are implemented.
jOOQ generation and PostgreSQL repository adapters (T20) are implemented.
Spring transaction wiring (T21), Kafka infrastructure (T23), Debezium outbox
delivery (T24), and Elasticsearch infrastructure and mapping (T25) are implemented.
Elasticsearch search and versioned indexing adapters (T26) are implemented.
The listing-change Kafka listener and delivery policy (T27) are implemented.
Background expiration scheduling (T28) is implemented. Failed-event retry remains
a plain Java flow without an operator HTTP endpoint.

## Local PostgreSQL

Task T18 adds PostgreSQL to [compose.yml](compose.yml). With a running Docker
runtime and Docker Compose v2, start it and wait for its health check:

```sh
docker compose up -d --wait postgres
```

The service uses the official PostgreSQL 18 image, with its named `postgres-data`
volume mounted at `/var/lib/postgresql`, as required by the
[official image's PostgreSQL 18 data layout](https://hub.docker.com/_/postgres).
The major-version tag receives PostgreSQL 18 maintenance updates. The database,
username and password are all `listing_service`, for local development. Connect
from the host at `localhost:5432` or from Compose services at `postgres:5432`.
The host port binds only to loopback; set `POSTGRES_PORT` when port 5432 is occupied:

```sh
POSTGRES_PORT=55432 docker compose up -d --wait postgres
```

The health check uses TCP so the image's temporary initialization server does not
report readiness. PostgreSQL starts with `wal_level=logical`, following the
[logical replication requirements](https://www.postgresql.org/docs/18/logical-replication-config.html).
Replication slot and WAL sender limits use PostgreSQL's defaults.
The image's bootstrap user has superuser and replication privileges; the local
Debezium connector uses it with the built-in `pgoutput` plugin. T24 automatically
creates the filtered `listing_outbox` publication and persistent replication slot.
The schema is managed by Flyway; see the migration workflow below.

Inspect readiness and replication settings:

```sh
docker compose ps
docker compose exec -T postgres psql -U listing_service -d listing_service \
  -c 'SHOW wal_level;' -c 'SHOW max_replication_slots;' -c 'SHOW max_wal_senders;'
```

`docker compose down` removes the container and network while retaining database
contents, including replication slots, in the named volume. Starting the service
again reuses that data. `docker compose down --volumes` deletes the local database
and its replication slots when a fresh database is wanted. Starting only
`postgres` does not run Flyway or start the other services. Spring Boot validates
and applies migrations during application startup. The application is not
containerized until T30; follow the startup ordering below before starting Connect.

## Kafka, outbox delivery and Elasticsearch

Spring Boot owns schema validation and migration. On a fresh database, start the
system in this order; PostgreSQL health alone does not mean the outbox table exists.
Use the isolated infrastructure check below to verify T23–T25 independently.

1. Start PostgreSQL, Kafka with its topic initialization, and Elasticsearch with
   its index initialization:

   ```sh
   docker compose up -d --wait postgres
   docker compose up -d kafka-init elasticsearch-init
   docker compose wait kafka-init elasticsearch-init
   ```

2. Start Spring Boot in another terminal and wait for Flyway validation/migration
   and application startup to complete successfully:

   ```sh
   ./gradlew bootRun
   ```

3. Start Connect and register the outbox connector only after that schema setup:

   ```sh
   docker compose up -d connect-init
   docker compose wait connect-init
   docker compose ps -a
   ```

Use the same ordering after schema changes. An existing connector resumes as soon
as Connect starts, so stop Connect before restarting the application to apply new
migrations. A bare `docker compose up -d` does not enforce this ordering while the
application runs outside Compose. T30 will make connector startup wait for
application readiness once the application is included in Compose.

The one-shot initialization jobs exit with status zero on success and a nonzero
status on failure; `compose wait` checks their exit status. The Connect health
check covers REST availability; `connect-init` additionally waits for the connector
task to run. Initialization can be repeated without deleting topics, connector
offsets or index data. Inspect failures with
`docker compose logs kafka-init connect connect-init elasticsearch-init` and the
application's Flyway logs.

The pinned images are Apache Kafka `4.1.1`, Debezium Connect `3.3.1.Final`,
Elasticsearch `9.6.0` and curl `8.17.0`. Allocate several GB of Docker memory for
the combined stack. If Elasticsearch reports a low `vm.max_map_count`, raise it
in the Docker Linux VM according to the [Elasticsearch Docker requirements](https://www.elastic.co/docs/deploy-manage/deploy/self-managed/install-elasticsearch-docker-prod).
These are local development services with supplied credentials, plaintext Kafka
and Elasticsearch security disabled; published ports bind to loopback. JVM heap
sizing uses the image defaults, including automatic sizing for Elasticsearch.
Connect uses its default worker group, internal-topic replication factors and
offset-flush interval; event converters are configured on the outbox connector.

| Service | Host address | Compose address | Host port override |
| --- | --- | --- | --- |
| PostgreSQL | `localhost:5432` | `postgres:5432` | `POSTGRES_PORT` |
| Kafka | `localhost:9092` | `kafka:9092` | `KAFKA_PORT` |
| Connect REST | `http://localhost:8083` | `http://connect:8083` | `CONNECT_PORT` |
| Elasticsearch | `http://localhost:9200` | `http://elasticsearch:9200` | `ELASTICSEARCH_PORT` |

Kafka runs a single combined broker/controller in KRaft mode with a named
`kafka-data` volume. KRaft settings and the single-broker consumer-offset
replication factor remain explicit because environment overrides replace the
Kafka image's bundled server template. Its separate internal and external
listeners advertise addresses reachable from Compose and the host respectively.
[Topic initialization](infrastructure/kafka/init-topics.sh)
creates the application topic `listing-changed.v1`, with three partitions, one
replica and seven-day retention. Connect's
`connect-configs`, `connect-offsets` and `connect-status` topics use compaction,
one partition and one replica. Single-node storage survives container recreation
but offers no node redundancy.

`init-topics.sh` accepts an optional first argument for the bootstrap address;
its default is `kafka:9092` for Compose. Containerized Java tests pass
`kafka:19092` to use their internal listener.

The [Debezium connector](infrastructure/connect/outbox.json) captures only
`public.outbox`. The [outbox EventRouter](https://debezium.io/documentation/reference/3.3/transformations/outbox-event-router.html)
routes directly to the stored `event_type` (currently `listing-changed.v1`), keys
records by `aggregate_id` (the listing ID), and retains the CDC timestamp as the
Kafka record timestamp. The application occurrence time stays in `occurredAt`;
the PostgreSQL `timestamptz` column is not used as a router timestamp override.
It expands JSONB into the complete event object without a Connect schema envelope
or a double-encoded JSON string. Event identity remains in the JSON and is also
provided by the router's event-ID header. The event's nested payload keeps
the listing version. No schema-version field is added. A new breaking contract
requires a matching topic to be initialized before producers start using it.

The connector keeps only required settings and behavior overrides. Defaults supply
one task, PostgreSQL port 5432, an initial snapshot, retention of the replication
slot on shutdown, event ID column `id`, payload column `payload` and no error
tolerance. The router filters delete events and tombstones, so a separate
`tombstones.on.delete` override is unnecessary. The existing slot and publication
names remain stable to preserve recovery state.

| Configuration field | Purpose |
| --- | --- |
| `connector.class` | Selects the Debezium PostgreSQL source connector. |
| `database.hostname` | PostgreSQL's Compose hostname, `postgres`. |
| `database.user` | Database login used for snapshots and logical replication. |
| `database.password` | Password for that login in the local setup. |
| `database.dbname` | Database containing the outbox table. |
| `topic.prefix` | Required Debezium source namespace; EventRouter overrides the final event topic name. |
| `plugin.name` | Uses PostgreSQL's built-in `pgoutput` decoder instead of the default `decoderbufs`. |
| `slot.name` | Names the persistent replication slot that retains the WAL needed for recovery. |
| `publication.name` | Names the PostgreSQL publication used by `pgoutput`. |
| `publication.autocreate.mode` | Creates or updates that publication to include only captured tables (`filtered`). |
| `table.include.list` | Restricts capture to `public.outbox`. |
| `transforms` | Enables the transformation alias `outbox`. |
| `transforms.outbox.type` | Implements that alias with Debezium's outbox EventRouter. |
| `transforms.outbox.table.field.event.key` | Uses `aggregate_id` as the Kafka key, grouping a listing's events in one partition. |
| `transforms.outbox.route.by.field` | Reads the destination contract/topic from `event_type`. |
| `transforms.outbox.route.topic.replacement` | Uses that value directly, without the default `outbox.event.` prefix. |
| `transforms.outbox.table.expand.json.payload` | Expands the JSON payload into an event object rather than an escaped JSON string. |
| `transforms.outbox.table.op.invalid.behavior` | Stops processing on unexpected outbox updates (`fatal`), instead of warning and skipping them. |
| `key.converter` | Serializes the aggregate ID as a plain string Kafka key. |
| `value.converter` | Selects JSON conversion at connector scope so its schema-envelope setting applies. |
| `value.converter.schemas.enable` | Emits the event JSON without a Connect schema envelope. |

`connect-init` uses an idempotent REST `PUT` to register the connector. The first
run snapshots existing committed outbox rows, then streams WAL using `pgoutput`.
Only committed inserts reach Kafka; rolled-back transactions do not. The connector
retains its replication slot on shutdown and resumes from Kafka-backed offsets
after restart. Delivery is at least once: a crash can replay an event, so T26 rejects
duplicate and out-of-order listing versions; the Kafka listener delegates delivery
to that operation. Unexpected updates
to the append-only outbox stop the connector rather than silently skipping them.
No connector-level error tolerance or automatic dead-letter recovery is enabled.
Keep the outbox and slot until consumers and recovery requirements allow a future
retention policy; a stopped connector can retain WAL and consume database disk.

The [index mapping](infrastructure/elasticsearch/listings.json) creates
`listings-v1` with one shard, zero replicas and a one-second refresh interval.
`id`, `currency` and `status` are keywords; `price` and `version` are longs.
`title` and `description` use the standard text analyzer for fuzzy matching, while
`title.autocomplete` is a [search-as-you-type field](https://www.elastic.co/docs/reference/elasticsearch/mapping-reference/search-as-you-type)
for title-prefix queries. Dynamic fields are rejected. The index stores snapshots,
including unavailable states; every search must filter `status=AVAILABLE`.

T26 uses `multi_match` with `type=bool_prefix` over `title.autocomplete`,
`title.autocomplete._2gram` and `title.autocomplete._3gram`, without fuzziness, for
autocomplete. Fuzzy search uses `multi_match` over `title^3` and `description`
with `fuzziness=AUTO:3,6`, `prefix_length=1` and `max_expansions=25`. Infrastructure
verification exercises representative queries and the availability filter; T26
adapter tests verify production queries and atomic external-version enforcement.
The mapping's `version` field alone does not enforce document ordering.

Elasticsearch's named `elasticsearch-data` volume retains documents and mappings.
Initialization creates the index only if missing and leaves an existing index
unchanged. Mapping changes require an explicit migration or a new index and reindex;
editing the JSON does not update an existing index. For a full local reset,
`docker compose down --volumes` deletes **all** database, Kafka and search data,
including replication slots and Connect offsets. Reset these together; retaining
only part of the CDC state can prevent recovery or replay old data.

Run the repeatable infrastructure check with Docker and Python 3 available:

```sh
python3 scripts/verify-infrastructure.py
```

The script uses a unique Compose project and temporary host ports, waits for
initialization jobs by container ID so already-finished jobs are checked, applies the
production migrations using a disposable Flyway CLI `11.15.0` container as
test-only setup, verifies an initial outbox snapshot, uncommitted/committed
and rolled-back delivery, listing-key/full-JSON routing, topic creation, and
recovery of an event committed while Connect is stopped. It recreates containers
with their volumes retained, verifies prefix and fuzzy queries plus unavailable
filtering, checks Elasticsearch persistence and repeated initialization, and
removes only its own project and volumes on exit. This is separate from the Java
unit/HTTP tests and `databaseTest`; it does not start application consumers or
claim end-to-end search convergence.

## Elasticsearch application adapter

`ListingSearchRepositoryElasticsearchImpl` uses Elastic's Java API and REST 5
clients pinned to `9.6.0`, matching the Compose server. Client types and the stored
JSON document remain inside `adapter.search`. `elasticsearch.url` defaults to
`http://localhost:9200` and respects `ELASTICSEARCH_PORT`; use `ELASTICSEARCH_URL`
for another node. Initialize `listings-v1` before serving searches.

Autocomplete uses `bool_prefix` over `title.autocomplete` and its two/three-gram
fields without fuzziness. Fuzzy search uses `title^3` and `description`,
`AUTO:3,6` fuzziness, a one-character exact prefix and at most 25 expansions.
Both queries filter `AVAILABLE`, use score order and the caller's validated limit,
and disable total-hit counting. Each shard query has a one-second timeout.
Both endpoints accept available matches from partial responses. Requests use the
cluster setting `search.default_allow_partial_results`, which defaults to `true`.
The repository reports whether query execution was incomplete without logging.
`SearchListings` logs a WARN with the search type and returned match count for
incomplete responses, including empty ones, then returns only the listings.
Both endpoints return projection arrays. Partial results may omit matches or affect ranking.
A complete response remains eventually consistent. Transport failures and errors
that prevent Elasticsearch from returning results still propagate.

Index writes use the listing UUID as document ID and strict external versioning.
Only a `409 version_conflict_engine_exception` proves duplicate/older delivery.
Full snapshots include unavailable states, retaining their version fence so stale
availability cannot reappear. A later available version can replace that snapshot.
No refresh is forced per write; the configured one-second refresh governs visibility.

I/O failures, HTTP 408/429 and server errors raise `RetryableException`; other
Elasticsearch rejections raise `PermanentException`. Transport connection timeout is one second,
socket and response timeouts are two seconds, and pool leasing waits at most
100 ms. Unknown client/runtime failures propagate. Spring closes the transport at
shutdown. Version 9.6.0 handles compression without the earlier Apache
decompression workaround. Compression remains disabled by default.

Run `./gradlew elasticsearchTest` with Docker to verify production mappings,
prefix/fuzzy behavior, relevance ordering, availability filtering and
versioned updates with duplicate/out-of-order delivery against an isolated
Elasticsearch 9.6.0 container. `./gradlew test` covers failure classification,
partial-result handling and use-case warning logs. The Kafka listener connects delivery to this indexing adapter.

`@WithElasticsearch` in the test `support` package provides `@SpringJUnitConfig`,
`classpath:application.properties` and the `elasticsearch` tag. It starts an isolated
single-node Elasticsearch `9.6.0` container with security disabled and a 512 MB heap,
publishes its mapped address through `elasticsearch.url`, and imports the production
`ElasticsearchConfiguration` for client and transport wiring. Spring owns the
container and transport lifecycle; compatible tests can reuse the cached context.

The annotation also registers injectable `ElasticsearchTestSupport` and initializes
`listings-v1` using `infrastructure/elasticsearch/listings.json` on context startup.
The support bean exposes `client()` for direct API access, `resetIndex()` to recreate
the listing index with its production mapping, and `refreshIndex()` to make writes
searchable. Reset is explicit between tests; it does not drain in-flight Kafka or
CDC events. The repository test imports only its adapter and resets the index in
`@BeforeEach`:

```java
@WithElasticsearch
@Import(ListingSearchRepositoryElasticsearchImpl.class)
final class ListingSearchRepositoryElasticsearchImplIntegrationTest {
  @Autowired private ElasticsearchTestSupport elasticsearch;
  @Autowired private ListingSearchRepositoryElasticsearchImpl underTest;

  @BeforeEach
  void setUp() throws Exception {
    elasticsearch.resetIndex();
  }
}
```

## Database migrations

[V1__initial.sql](src/main/resources/db/migration/V1__initial.sql) is the schema
source of truth. It creates `listings`, `reservations`, `outbox` and `failed_events`
in one migration, producing the schema shown in the ERD. Mutable tables
have `created_at` and `updated_at` immediately after their primary key; the
append-only outbox and failure store have only `created_at`. Reservation `status`
is the final column, after `expires_at`. The failure store records the original
versioned topic in `event_type`, matching the outbox routing column.

This consolidated migration initializes a fresh database. Existing databases with
the previous migration history require recreation before using this baseline.

Reservations reference their listing through a foreign key. Outbox aggregate IDs
are caller-supplied metadata without a listing foreign key.
The partial unique index `uq_reservations_listing_id_active` permits only one
`ACTIVE` reservation per listing, including an expired hold pending cleanup.
Closed holds remain as history.
The partial index `idx_reservations_expires_at_listing_id_active` supports
selecting active holds by expiry and listing ID. PostgreSQL enums `listing_status`
and `reservation_status` enforce the supported lifecycle statuses. Check constraints
enforce nonnegative prices, positive listing versions, three-letter uppercase
currency codes and expiry after the reservation time. Outbox entries are
identified by their UUID; multiple distinct events may carry the same listing
version. The generic failure store gives each recording its own UUID, retaining
the original topic,
complete event JSON and diagnostic without coupling it to a listing or deduplicating
repeated failures.

Spring Boot's Flyway starter applies and validates migrations at startup using
the configured data source. Its database initialization ordering makes migrations
run before JDBC operations and jOOQ `DSLContext` beans are initialized.
Custom beans that access the database during initialization must use
`@DependsOnDatabaseInitialization`, following
[Spring Boot's initialization guidance](https://docs.spring.io/spring-boot/how-to/data-initialization.html).
The default JDBC URL is `jdbc:postgresql://localhost:5432/listing_service`, using
the local Compose credentials; `POSTGRES_PORT` also changes the application's default
port. Override `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and
`SPRING_DATASOURCE_PASSWORD` for other environments.
Schema changes belong in new versioned migrations; do not edit an applied migration.

Migration application, validation and constraints were verified against a clean
PostgreSQL 18 instance during T19 implementation. Repository integration tests now
apply these migrations to their own temporary database.

## jOOQ generation and PostgreSQL adapters

With JDK 27 and a running Docker runtime, generate the SQL types explicitly:

```sh
./gradlew generateJooqClasses
```

The [jOOQ Docker Gradle plugin](https://github.com/monosoul/jooq-gradle-plugin)
wires this task into Java compilation. On a clean build it starts an isolated
PostgreSQL 18 container, applies the SQL files in `src/main/resources/db/migration`,
and introspects that schema with jOOQ, without starting the application or using a
shared database. The plugin closes its container afterward. The Spring Boot BOM
aligns generation dependencies with runtime Flyway, jOOQ and JDBC driver versions.
Generated tables and records live under
`build/generated-sources/jooq`, are ignored by Git and excluded from Spotless's
`src/**/*.java` target. Do not edit them. Migration files, plugin configuration and
the generation classpath are task inputs; unchanged incremental builds reuse the
generated files.

The four package-private adapters in `adapter.persistence` implement the listing,
reservation, outbox and failed-event repository ports. Generated SQL types remain
inside that boundary. Mappings preserve IDs, currencies, minor-unit prices,
statuses and timestamps; PostgreSQL timestamps retain microsecond precision.
`Listing` components follow the `listings` column order: `id`, `createdAt`,
`updatedAt`, `sellerId`, `title`, `description`, `price`, `currency`, `status`,
`version`. Listing and reservation timestamps, repository expiry cutoffs, and
use-case time values use `OffsetDateTime`. Database reads retain the returned
offset. Clock reads convert immediately to UTC;
test clocks convert back to `Instant` only where required by the Java `Clock` API.
Updates preserve immutable identities and creation/hold times and throw when the
target row is missing. Constraint and database failures propagate to the caller.

Callers own transaction boundaries and must lock the listing before reading its
active hold. They must use `READ COMMITTED` isolation for expiration claims;
repository adapters do not check transaction state or isolation. A single query
joins listings and reservations, filtering `RESERVED` listings, `ACTIVE` holds and
`expires_at <= expiresAtUpperBound`, ordered by expiry then listing ID and bounded
by the requested limit. `FOR UPDATE OF listings, reservations SKIP LOCKED` locks both
rows until the caller's transaction ends. Locking both joined rows allows PostgreSQL
to recheck eligibility after concurrent updates, so superseded holds are omitted
and a later batch can reconsider the replacement; see
[PostgreSQL's locking rules](https://www.postgresql.org/docs/18/sql-select.html#SQL-FOR-UPDATE-SHARE).
Listings without an active expired hold are excluded. The adapter has no
`ListingRepository` dependency. Application-clock expiry decisions remain in the
application flow after locking.

`OutboxRepository.insert` accepts a generic `OutboxEntry<T>` carrying its ID,
creation time, aggregate ID, aggregate type, event type and payload, ordered to
match the outbox table. Creation time uses `OffsetDateTime`. The adapter
stores this metadata unchanged and serializes only `entry.payload()` as JSONB,
using the caller's Spring-managed connection. It has no event-specific routing
constants or dependency on `ListingChangedEvent`.

Listing use cases use `ListingChangedEvent.toOutboxEntry()` to wrap a complete `ListingChangedEvent`,
supplying the listing ID, event ID and occurrence time, aggregate type `Listing`
and event type `listing-changed.v1`. The listing version remains in the event
payload for indexing. Failure inserts
generate a separate UUID and application-clock creation time, serialize the complete
generic event and preserve its original topic and diagnostic. The adapter uses the
caller's transaction, or JDBC auto-commit when no transaction is active. A caller
with an explicit transaction owns its commit and rollback; an uncertain retry can append another record for the
same event.

Run the PostgreSQL repository tests with Docker available:

```sh
./gradlew databaseTest
```

Each repository adapter has its own integration test class. The reusable
`@WithPostgresql` annotation in the test `support` package imports a Spring-managed
PostgreSQL 18 container and supplies its dynamically mapped datasource URL and
credentials. Logical replication is enabled for future CDC tests. The container
starts before datasource initialization and stops when its Spring context closes;
tests with the same cached context share the container.

The annotation supports test classes and composed annotations and is inherited by
subclasses. It imports the minimal Spring Boot persistence auto-configuration:
datasource, Flyway migrations, JDBC transaction manager, transaction support, jOOQ
and Jackson for repository JSONB payloads. It also imports conditional clock
configurations: the default supplies a UTC `Clock` fixed at `Fixtures.NOW`;
setting `test.clock.adjustable=true` selects an injectable `AdjustableClock` instead.
The annotation includes `@SpringJUnitConfig`, loads `classpath:application.properties`
and adds the `database` tag. Application beans remain explicit; the annotation
does not enable broad auto-configuration or clear data. For example:

```java
@WithPostgresql
@Import(ListingRepositoryJooqImpl.class)
final class ListingRepositoryTest {}
```

Each PostgreSQL integration test declares `@WithPostgresql` and performs cleanup
before each test. Each concrete test explicitly imports the repository adapter
under test and any adapters needed to arrange its data. Transaction executor tests
explicitly import their collaborating adapters.
The shared fixed clock supplies deterministic timestamps.
Listing and reservation factories live in the test `fixture` package.
`@WithPostgresql` also registers injectable `PostgresqlTestSupport` for explicit
repository-data cleanup and independent JDBC connections. The caller closes each
connection. Its static `tryLockingListing` operation supports lock assertions.
Tests access jOOQ through `postgres.dslContext()` for SQL execution and typed
queries, and use `postgres.transactionTemplate().execute(...)` for Spring
transaction callbacks. Each call to `transactionTemplate()` returns a fresh template.
They do not inject `DSLContext` or the transaction manager separately.
Each repository test injects this bean and invokes cleanup in `@BeforeEach`;
cleanup is not automatic when using the annotation alone and does not drain CDC,
Kafka or Elasticsearch.
The current repository assertions compare timestamp offsets with UTC fixtures;
on hosts using another timezone, run
`JAVA_TOOL_OPTIONS=-Duser.timezone=UTC ./gradlew databaseTest`.
The tests use the production migrations and Spring/jOOQ wiring
to verify snapshots, updates, constraints, lock retention, skip-locked expiry
claims, routing metadata, generic JSON preservation, caller-controlled rollback
and database failures. The application-flow and HTTP tests run in `test`;
`databaseTest` is an explicit additional check. Docker is needed whenever source
generation runs and for every database test run; neither workflow uses the Compose
database. Transaction executor tests also verify commit visibility, rollback across
state and outbox writes, null-result commits and nested-boundary rejection. Expiry
handling is covered separately by use-case tests. Full business-flow race and whole-batch
rollback verification remains T22.

## End-to-end tests

Run the listing write-and-sync, concurrent-reservation, cancellation and scheduled
expiration E2E tests with Docker available:

```sh
./gradlew e2eTest
```

`src/e2eTest/java/com/onurkayabasi/listingservice/ListingWriteAndSyncTest.java`
starts the complete Spring application on a random HTTP port with isolated
PostgreSQL, Kafka, Debezium Connect and Elasticsearch containers. Its two tests
create and update available listings through HTTP, directly verify all listing
columns and the outbox event (including its JSON snapshot) in PostgreSQL, check the
read API, and wait up to 60 seconds for the expected projection through both search
and autocomplete APIs.
Scenario-specific assertions remain in the test, while package-private helpers in
`src/e2eTest/java` share listing HTTP calls (`ListingApi`), outbox
snapshot/history assertions (`ListingOutboxAssertions`), and search polling
(`ListingSearchAssertions`) with `ConcurrentReservationsTest` and
the cancellation and expiration tests. `ListingApi` creates
one HTTP client per test from the random server port with a 30-second read timeout;
`ListingApi` owns all HTTP calls for creating, reading, updating, reserving, cancelling and
searching listings. `ListingSearchAssertions` uses it for search and autocomplete
requests while retaining polling and response assertions. It uses the real outbox,
CDC and Kafka consumer flow without mocks,
direct Kafka publication or a forced Elasticsearch refresh. The update test first
waits for the initial projection, then verifies changed fields at version 2 and both
outbox snapshots. Search assertions allow other tests' listings in the shared index;
database assertions select the listing ID and outbox snapshot version. Failure
scenarios are not covered by the listing write-and-sync tests.

`ConcurrentReservationsTest` adds three reservation scenarios against the same kinds
of real dependencies: ten buyers competing for an available listing, a successful
buyer retrying without extending the hold, and ten buyers competing to replace an
expired hold before scheduled cleanup. Each test creates its own listing through
HTTP. The competing requests run concurrently on virtual threads. Exactly one
request must return HTTP 201 and the other nine HTTP 409, with only one active hold.
Conflict responses must include problem details identifying the unavailable listing.
The read API verifies the complete persisted listing snapshot, including its version.
Database assertions verify reservation history and the complete
set of outbox snapshots, including release and replacement versions for expiry.
The shared outbox assertions verify event metadata and complete JSON snapshots;
history checks also reject missing, duplicate, or additional events.
The retry must preserve the reservation, timestamps, location, listing version
and event count.

These reservation tests set `test.clock.adjustable=true` for an adjustable clock
and disable scheduled expiration so expiry is exercised by incoming requests.
They advance time by five minutes for retries and to the original expiry instant
for replacement, without waiting 15 minutes. Search assertions wait for the final
`RESERVED` document version in Elasticsearch and exclusion from the HTTP autocomplete
endpoint, using the real CDC and consumer pipeline without forcing a refresh.
Each wait has a deadline; the tests do not assume which competing buyer wins.
Run only these three scenarios with:

```sh
./gradlew e2eTest --tests '*ConcurrentReservationsTest'
```

`ReservationCancellationTest` covers buyer cancellation before expiry and exactly
at expiry before scheduled cleanup. Both tests create and reserve a listing through
HTTP and wait for its reserved state in Elasticsearch before cancelling. Successful
cancellation returns HTTP 200 and persists a `CANCELLED` reservation. Cancellation
at expiry returns HTTP 409 with problem details while committing an `EXPIRED`
reservation. Both cases verify the persisted reservation, the released `AVAILABLE`
listing through the read API, the complete outbox history, and eventual availability
through search and autocomplete. The adjustable clock avoids waiting for expiry,
and scheduled expiration is disabled so the cancellation request performs cleanup.
Run only these two scenarios with:

```sh
./gradlew e2eTest --tests '*ReservationCancellationTest'
```

`ReservationExpirationTest` runs the real expiration scheduler every 200 milliseconds
with an adjustable clock. It reserves two listings five minutes apart, waits for
both reserved projections, and advances time to the first hold's exact expiry.
Without an incoming request triggering cleanup, it waits for the first reservation
to become `EXPIRED`, its listing to become `AVAILABLE`, and exactly one release
event in its outbox history. Search and autocomplete must eventually show the
released listing. The later reservation, its reserved listing and outbox history
must remain unchanged. Run this scenario with:

```sh
./gradlew e2eTest --tests '*ReservationExpirationTest'
```

The infrastructure annotations and data fixtures live in `src/testFixtures/java`
so both `test` and `e2eTest` can reuse them. `@WithDebezium` composes
`@WithPostgresql` and `@WithKafka`, connecting them through a shared Docker network.
Kafka initialization runs `infrastructure/kafka/init-topics.sh` inside the broker
before clients or Connect start, creating the listing and compacted Connect topics.
Connect starts only after Flyway has migrated. The setup copies
`infrastructure/connect/register.sh` and a copy of
`outbox.json` containing the test database credentials into Connect, then runs the
same registration script used by Compose. The script registers the connector and
waits for its task to run; a nonzero exit fails test startup. Connect uses the
pinned `3.3.1.Final` image and Kafka's internal
listener; the application uses the broker's mapped host address.

The PostgreSQL test configuration imports both clock configurations from the shared
test fixtures. Property conditions select `FixedClockTestConfiguration` by default
and `AdjustableClockTestConfiguration` when `test.clock.adjustable=true` is set,
for example in `@SpringBootTest(properties = "test.clock.adjustable=true")`.
Tests do not need to import either clock configuration manually. The selected
configuration provides a primary bean that coexists with the application's system
clock and starts at `Fixtures.NOW` in UTC. Tests that advance time inject
`AdjustableClock` and call `setInstant(...)`; reset it in `@BeforeEach` because
Spring can reuse the context between tests. Zone views share the same adjustable
instant. The `e2eTest` task sets UTC for deterministic
timestamp comparisons. It runs separately from `test` and `check` and does not
discover the narrower integration tests. Spring closes the containers, network and
client resources when the test context shuts down.

## Build and run

Install JDK 27 and make it discoverable by Gradle. No system Gradle installation is
required; the wrapper downloads its pinned distribution on first use. A running
Docker runtime is required for jOOQ generation on a clean build.

Build and run the tests:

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

Use spaces with a default indentation size of two. Local VS Code settings are
ignored by Git; configure your editor to match the formatter.

Spotless formats Java sources with google-java-format's two-space Google style,
including import cleanup, and Gradle Kotlin scripts with ktfmt's Google style.
It also removes trailing whitespace and ensures a final newline in Gradle
properties and the version catalog. Formatting checks run automatically as part
of `check` and `build`.

Once the production ports are implemented and registered, start the application:

```sh
./gradlew bootRun
```

Or run the executable archive with Java 27:

```sh
java -jar build/libs/listing-service-es-0.0.1-SNAPSHOT.jar
```

Spring MVC now supplies an HTTP server. `UseCaseConfiguration` in the `usecase`
package wires the eight application use cases through package-private constructors
to `ListingRepository`, `ReservationRepository`, `OutboxRepository`,
`ListingSearchRepository`, `TransactionalExecutor` and the configured clock. Normal
runtime startup requires those port beans. PostgreSQL repository beans are supplied
by T20, the transaction adapter by T21 and the search adapter by T26. The flow and HTTP
tests use mocks, while repository tests use isolated PostgreSQL instances.
`ReservationExpirationScheduler` runs one synchronous `ExpireReservations` batch
per tick. The first run starts after the configured delay; each later run waits
that delay after the previous run completes. Runs do not overlap within an
instance. Multiple instances use the existing skip-locked claims; no distributed
scheduler lock is needed.

| Property | Default | Meaning |
| --- | --- | --- |
| `scheduling.reservation-expiration.enabled` | `true` | Start the background scheduler |
| `scheduling.reservation-expiration.batch-size` | `100` | Maximum reservations claimed per transaction; must be positive |
| `scheduling.reservation-expiration.fixed-delay-ms` | `5000` | Initial delay and delay between completed runs, in milliseconds; must be positive |

Override these through Spring configuration or the corresponding environment
variables, for example `SCHEDULING_RESERVATIONEXPIRATION_BATCHSIZE=200`. Invalid bounds
fail startup when scheduling is enabled. Set
`SCHEDULING_RESERVATIONEXPIRATION_ENABLED=false` to disable background expiration.

The scheduler logs failures with stack traces at ERROR and tries again on the next
scheduled tick, leaving the use case's rollback behavior intact. Full batches log
WARN because a backlog may remain; repeated warnings suggest increasing throughput
or investigating slow dependencies. Enable
`logging.level.com.onurkayabasi.listingservice.entrypoint.scheduling=DEBUG` to see
batch starts and completion counts, including empty batches.
A start without a matching completion or failure helps identify a blocked run.
A full batch waits for the next tick rather than draining in an unbounded loop.

Run the scheduler tests without external services:

```sh
./gradlew test --tests '*scheduling.*'
```

Domain records assume semantically valid input. HTTP entrypoints validate DTOs
with Jakarta Bean Validation before conversion, without repeating validation in
the records. The Kafka listener trusts events produced by the listing outbox and
deserializes them directly into `ListingChangedEvent`. Listing, search projection and event payload `price` values use the currency's minor unit (for
example cents for EUR or yen for JPY).

Swagger UI is served at `/swagger-ui.html`; the static API contract is available
at `/openapi.yml`. The source of that contract is
[openapi.yml](src/main/resources/static/openapi.yml). Edit this file when changing
HTTP routes, request constraints, response fields or error contracts; documentation
is not generated from controller annotations. The UI loads its contract and assets
from the application, with the external Swagger validator disabled. Both
documentation URLs require no user header, and their relative URLs support a servlet
context path. Swagger's request forms accept `X-User-Id` as an ordinary header for
write operations. Documented endpoint responses follow the implemented validation
and use-case flows; framework-only statuses and speculative adapter failures are
omitted.

HTTP endpoints use JSON and delegate to the existing use cases:

| Method | Path | Successful response | User header |
| --- | --- | --- | --- |
| POST | `/listings` | 201, listing snapshot and Location | Required |
| GET | `/listings/{id}` | 200, listing snapshot | None |
| PUT | `/listings/{id}` | 200, updated listing snapshot | Required |
| POST | `/listings/{listingId}/reservations` | 201, reservation snapshot and Location | Required |
| DELETE | `/listings/{listingId}/reservations/{reservationId}` | 200, cancelled reservation snapshot | Required |
| GET | `/listings/autocomplete?query=bike&limit=10` | 200, projection array | None |
| GET | `/listings/search?query=bike&limit=20` | 200, projection array | None |

Writes take the seller or buyer UUID from `X-User-Id`. This header is trusted as
supplied; there is no authentication or HTTP authorization layer. Existing use-case
seller-ownership and reservation-buyer checks still apply. Read and search requests
require no identity. The `CompleteSale` trigger is assumed; no payment confirmation
consumer or completion endpoint is required.

Create and update bodies contain `title` (nonblank, at most 200 characters),
`description` (nonblank, at most 10,000 characters), `price` (required nonnegative
64-bit integer in currency minor units), and `currency` (required Java-supported
ISO currency code). JSON fractional numbers are rejected for integer fields rather
than truncated. IDs in paths and required user headers must convert to UUIDs.
Search results retain the repository's ranking; an empty result is `[]`.

`GlobalExceptionHandler` uses Spring `@RestControllerAdvice` and `@ExceptionHandler`
to return `application/problem+json` with `title`, `status` and `detail`.
Missing/malformed required headers, invalid IDs, invalid JSON and Bean
Validation failures return 400 before invoking a use case. Unsupported methods and
media types retain their HTTP status and protocol headers. Application mappings are:

| Exception | HTTP status |
| --- | --- |
| `NotFoundException` | 404 |
| `ForbiddenException` | 403 |
| `ConflictException` | 409 |
| `UnprocessableContentException` | 422 |
| `RetryableException` | 503 |
| Unmapped exceptions, including generic `PermanentException` | 500 |

Known business errors retain their messages. Temporary and unexpected failures are
logged and use generic response details without backend diagnostics. Use cases and
application exception types remain independent of HTTP. Each controller has a
separate integration test class using Spring MVC with mocked use cases to verify
its routes, responses, identity mapping and input validation, including search
defaults and bounds where applicable. `GlobalExceptionHandlerIntegrationTest` uses
a dedicated test controller to verify all exception mappings, HTTP error headers,
and generic details for internal failures. Response bodies are compared
structurally against explicit JSON literals with JSONPath and AssertJ,
independently of domain-object serialization. The full application startup test
supplies mocked ports and exercises the Spring wiring.

`ListingChangedEvent` carries an event ID, occurrence time and a
dedicated `Payload` record nested in the same file. The payload contains the
listing's `id`, `version`, `title`, `description`, `price`, `currency` and `status`,
including unavailable states so indexing can replace stale availability. It covers
the full search document while allowing the event contract to evolve independently
of both `Listing` and `ListingSearchProjection`.
`ListingChangedEvent.toOutboxEntry()` supplies outbox metadata from this event: the aggregate ID
comes from the listing ID, and the entry ID and creation time match the event ID
and occurrence time. Kafka uses the aggregate ID as its key, and indexing uses
the event payload's `version`. The outbox has no separate version column.
The event factory copies the listing's `updatedAt` (`OffsetDateTime`) to
`occurredAt`, preserving its offset. Outbox metadata uses the same `OffsetDateTime`.
Both mapping factories copy the minor-unit price and currency without conversion
or rounding.

Compatible event contract changes stay in the same Kafka topic. Breaking changes
use a new topic, for example `listing-changed.v2`. The outbox's `event_type` retains
the versioned contract used for topic routing. Failure records and direct retry must
preserve the original topic to identify the contract. The event has no schema
version field; the payload's `version` tracks listing revisions for stale-update
protection.

`IndexListingChangedEvent.execute(Command)` is the shared indexing operation for
consumption and direct operator retry. It maps the event's full payload to
`ListingSearchProjection` and calls `ListingSearchRepository.apply` once using the
listing ID and version. Reserved and sold snapshots prevent stale available events
from restoring availability. The operation returns `IndexingResult.Applied` or
`IndexingResult.DuplicateOrOlder` and propagates every failure.

The Kafka listener calls `IndexListingChangedEvent` directly, treating
both indexing results as successful consumption. The direct operator retry flow
returns the same actual outcome to its caller. The repository atomically creates
the document or replaces it only with a strictly newer listing version, verifying
equal/newer versions before reporting duplicate or older events.

Application exceptions use two extensible base types: `RetryableException` for
failures safe to retry, and `PermanentException` for failures requiring correction.
`ConflictException`, `ForbiddenException`, `NotFoundException` and
`UnprocessableContentException` extend `PermanentException`. Specific adapter
exceptions can extend either base according to retryability; unclassified runtime
exceptions propagate from the processing flow and are recorded immediately by
the Kafka error handler.

The repository adapter classifies temporary failures, including timeouts with
uncertain write outcomes, as `RetryableException`, and failures requiring
correction as `PermanentException` or a subtype. `IndexListingChangedEvent`
propagates every exception unchanged. No application retry loop, backoff port,
waiting or consumption wrapper is implemented.

`ListingChangedListener` consumes `ListingChangedEvent` records from
`listing-changed.v1` in the `listing-service` consumer group. Spring Kafka's JSON
deserializer is configured in `listingChangedKafkaListenerContainerFactory`, which
the listing listener selects explicitly. It targets `ListingChangedEvent` and
ignores type headers only for that listener. Shared Kafka properties contain no
default event type; another listener can use its own factory and event type. The
shared `kafkaErrorHandler` bean supplies the same retry and recovery policy to
listener factories. The events come from this service's outbox, so the listener
assumes valid payloads and delegates
to `IndexListingChangedEvent` without another DTO or validation layer. There is no
payment event consumer.

The Kafka error handler uses one simple policy:

- `RetryableException`: retry up to `kafka.max-retries` times, waiting
  `kafka.retry-delay-ms` between attempts. If all attempts fail, persist
  the event and failure in `failed_events`.
- Permanent and unexpected processing exceptions: persist to `failed_events`
  immediately, without retrying the processing operation.

The defaults are **3 retries** with **1000 ms** between them: one initial attempt
plus up to three additional attempts. Setting `kafka.max-retries=0`
disables retries. Spring Kafka classifies underlying exceptions inside listener
wrappers, including subclasses of `RetryableException`. Retry delays block the
consumer thread between polls; stopping the container interrupts the delay.

`FailedEventRecoverer` is shared across listeners. It passes `record.value()` and
the original topic to `RecordFailedEvent<Object>` without a payload cast or an
`Event` base type. It passes the underlying `Throwable` unchanged, including checked
exceptions, without wrapping it just for diagnostic recording. Recovery does not
read any event-specific fields; the original topic identifies the contract for
later retries. Listener factories reuse the
same `kafkaErrorHandler` bean while retaining their own deserializers.

The recoverer calls `RecordFailedEvent` directly, without `TransactionalExecutor`.
Recording performs one INSERT, committed by JDBC auto-commit before returning.
Kafka considers recovery complete only after that call succeeds.
If failure persistence fails, the offset stays uncommitted and recovery is attempted
again; processing retries do not restart after a recovery failure.

Spring Kafka disables Kafka consumer auto-commit by default. Offset commits use
the container's default synchronous `BATCH` mode:
only successful indexing or completed durable recovery allows its offset to
advance. Failed and subsequent records in a partition remain uncommitted during
incomplete processing. Restart or rebalance can redeliver uncommitted work;
versioned indexing tolerates duplicates and stale snapshots. A crash after a
failure insert but before offset commit can produce another failure record.
`spring.kafka.bootstrap-servers` defaults to `localhost:${KAFKA_PORT:9092}`; override
it for another broker. The listing listener starts with the application. Delivery
policy lives entirely in the Kafka entrypoint.

`RecordFailedEvent<T>.execute(Command<T>)` accepts an event, its original
topic and the `Throwable` selected by the caller's policy. It builds
`FailedEvent<T>` and calls `FailedEventRepository.insert` once, propagating every
persistence failure. It does not classify exceptions, retry or acknowledge
messages. The generic envelope and repository support other application event types
as well as listing changes. Only after durable recording succeeds may the Kafka
error handler treat recovery as complete and allow acknowledgment. Failure to
record, including another `PermanentException`, must leave the message unhandled.

The PostgreSQL adapter stores records in `failed_events`, shown in the
ERD, with a generated failure-record ID, `created_at`, `event_type`, the
complete event as JSONB `payload`, and `error`. Failure records are append-only
and have no `updated_at`. The record ID identifies the operator retry target
independently of event identity. No listing foreign key is required because
failures can concern other event types and external services. The original topic
identifies the serialization contract and must be preserved during storage and
decoding. Exhausted retryable failures, permanent failures and unexpected
processing failures are all persisted in `failed_events`.

Repeated recording after uncertain durability or a crash must be safe.
`RecordFailedEvent` delegates insertion without creating a transaction. The caller
must complete any transaction around failure recording before treating recovery
as successful and acknowledging the event.

`RetryFailedEvent<T, R>.execute(Command<T>)` directly invokes a processor selected
for the failed record's original topic and event type. It passes the original topic
and unchanged event to that processor, returning its actual outcome in `Result<R>`.
For listing events the processor invokes `IndexListingChangedEvent`, so operators
can distinguish applied from already superseded results. Permanent, retryable and
unknown failures all propagate to the operator entrypoint. A failed direct retry
cannot appear successful through failure recording.

Direct retry performs one attempt, retains the original failure record and does
not publish to Kafka, schedule retries, or acknowledge consumer offsets. There is
no automatic failure replay loop. An operator must correct the cause and
explicitly request another attempt. Repeated and concurrent listing retries are
protected by listing versions; other event handlers need their own idempotency.

No operator HTTP endpoint or persisted-failure lookup/dispatch adapter is provided.
Programmatic callers of `RetryFailedEvent` supply an already decoded failure and
its typed processor. Loading and decoding stored failures remains outside this
implementation's scope.

Tests verify full snapshot mapping and failure propagation, actual indexing and
direct retry outcomes, generic event/result types, original topic preservation,
failure diagnostics, persistence error propagation and explicit repeated attempts.
`@WithKafka` in the test `support` package imports a Spring-managed Apache Kafka
`4.1.1` container and minimal Kafka and Jackson auto-configuration. Its dynamically
mapped bootstrap address is supplied before Kafka clients initialize. String keys
and byte-array values allow tests to publish JSON using the auto-configured
`JsonMapper` and `KafkaTemplate`; consumers start from the earliest offset and
disable auto-commit. Before exposing the broker to Spring clients, the setup runs
`infrastructure/kafka/init-topics.sh` inside Kafka and fails startup on a nonzero
exit. The script creates the listing and Connect topics using the same definitions
as Compose; there are no duplicate Java topic declarations. The listing topic has
three partitions, one replica and seven-day retention. Container lifetime follows the Spring context,
including context reuse across compatible tests.

Like `@WithPostgresql`, the annotation supports inheritance and composition. It
does not select application listeners, set a consumer group, add test tags or clear
messages. Tests declare their group and application beans explicitly. For example:

```java
@WithKafka
@SpringJUnitConfig
@Import({KafkaConfiguration.class, ListingChangedListener.class})
@TestPropertySource(properties = "spring.kafka.consumer.group-id=listing-service-test")
final class ListingListenerTest {
  // Supply the listener's use-case dependencies using test beans or mocks.
}
```

`@WithKafka` registers injectable `KafkaTestSupport`; its `send(topic, key, event)`
method serializes JSON and waits up to ten seconds for broker acknowledgment.
Its `startListener` method waits for partition assignment and `stopListener` stops
the registered listener, keeping registry access inside the support bean.
`ListingChangedListenerIntegrationTest` declares `@SpringJUnitConfig`, `@WithKafka`
and the `kafka` tag directly and injects `KafkaTestSupport`.
It uses the containerized broker and mocked `IndexListingChangedEvent` and `RecordFailedEvent`
use cases. It waits for all three topic partitions to be assigned and verifies
only event forwarding, configured retries, recording after retries are exhausted,
and immediate recording of non-retryable failures. It does not use a database or
assert Kafka offsets. Run it with:

```sh
./gradlew kafkaTest
```

Tests needing both integrations can compose the annotations and inject the support
beans directly, following the same pattern as the existing integration tests:

```java
@WithPostgresql
@WithKafka
final class CombinedInfrastructureTest {
  @Autowired private KafkaTestSupport kafka;
  @Autowired private PostgresqlTestSupport postgres;
}
```

End-to-end tests can use the same support beans with `@SpringBootTest` and their
remaining infrastructure annotations. Cleanup must account for in-flight events
and indexed documents as well as database state.

Docker is required for `kafkaTest`; `test` excludes the `kafka`, `database` and
`elasticsearch` tags. Run all suites and formatting checks with:

```sh
JAVA_TOOL_OPTIONS=-Duser.timezone=UTC ./gradlew check databaseTest elasticsearchTest kafkaTest e2eTest
```

Elasticsearch version enforcement is verified separately by `elasticsearchTest`.

Application flows use `TransactionalExecutor.execute` to keep repository changes and
outbox inserts in one atomic operation. Its synchronous callback runs once; its
result is returned after commit, and failures propagate with rollback on callback
failure. Callback results may be null; a null result still commits successfully.
Callbacks must not contain nontransactional side effects or nested
transaction-boundary calls. `TransactionalExecutorSpringImpl` uses Spring's
`TransactionTemplate` at READ COMMITTED isolation with the auto-configured JDBC
transaction manager. Spring Boot's transaction-aware jOOQ connection provider
binds listing, reservation, outbox and failure-store operations to the same
connection for the synchronous callback. Locks remain held until commit or
rollback. An enclosing transaction is rejected so the boundary cannot return
before its commit. The callback runs once without retries; commit failures
propagate. The adapter does not read or cache time: use cases retain their
post-lock reads of the configured application clock.

`CreateListing.execute(Command)` creates an `AVAILABLE` listing at version `1`.
The command carries the seller identity supplied through `X-User-Id` and validated
listing fields; the result contains the committed listing snapshot. Inside one transaction callback,
the flow reads the configured clock, generates a listing ID, inserts through `ListingRepository.insert`,
then inserts an `OutboxEntry<ListingChangedEvent>` with a separate generated event
ID through `OutboxRepository.insert`. The creation, update and event occurrence timestamps share that
time read. Prices and currencies pass through unchanged. Any failure propagates to
the transaction boundary; the result is returned only after successful commit.
`ListingChangedEvent.toOutboxEntry()` supplies `listing-changed.v1` as the event contract for routing.
These ports and the use case live under `com.onurkayabasi.listingservice` and reuse
the existing domain and transaction types. The Kafka listener delegates listing events to the indexing use case; the search
adapter implements versioned Elasticsearch indexing.

`ReadListing.execute(Command)` retrieves the authoritative listing through
`ListingRepository.findBy(id)`, including reserved or sold listings. Missing
listings raise `NotFoundException`; reads do not lock or change state.

Autocomplete request validation uses Jakarta Bean Validation with `@Validated`
at the HTTP controller. The controller requires a nonblank query of at most 200
characters, strips surrounding whitespace, and accepts a limit from 1 through 10
(default 10) before constructing the application command.

`SearchListings.execute(Command)` handles both search types through a nested
`Type` enum. `AUTOCOMPLETE` delegates to `ListingSearchRepository.autocompleteSearch`
for title-prefix matches without typo correction or description matching. `FUZZY`
delegates to `ListingSearchRepository.fuzzySearch` for typo-tolerant title and
description matches in descending relevance order. Both repository methods filter
indexed `AVAILABLE` listings and return at most the requested limit.

Both repository methods return `ListingSearchResult`, preserving available matches
and whether query execution was incomplete. The use case preserves adapter order,
logs a WARN for incomplete execution and discards the indicator before returning
to the controller. It returns an empty match list when none were returned and
propagates search failures without database reads, transactions or writes.
Both HTTP endpoints expose only the matching projections as arrays. Results may be stale and cannot guarantee reservation availability.
The T26 adapter defines bounded fuzziness and relevance scoring; callers
cannot supply tuning settings. Separate HTTP endpoints select the command type
and validate their respective limits.

As with autocomplete, search controller validation uses Jakarta Bean Validation
with `@Validated`. The controller requires a nonblank query of at most 200
characters, strips surrounding whitespace, and accepts a limit from 1 through 100
(default 20). Current use-case tests verify delegation,
preservation of ranked projections, empty results and failure propagation against
the port. Matching, availability filtering and relevance scoring are adapter
responsibilities verified against real Elasticsearch by `elasticsearchTest`.

`UpdateListing.execute(Command)` locks through `ListingRepository.findByForUpdate(id)`
inside one transaction and verifies seller ownership. A status switch delegates
available, reserved and sold paths to separate private methods. Sold listings
are rejected before reading the clock.
It reads post-lock time and releases any expired active hold before requiring
`AVAILABLE` status. Missing listings, other callers and unavailable listings raise
`NotFoundException`, `ForbiddenException` and `ConflictException`, respectively.
The flow replaces title, description, minor-unit price and currency, preserving
identity, seller and creation time. It increments the version with overflow
protection, sets `updatedAt`, calls `ListingRepository.update`, and inserts a
snapshot event through `OutboxRepository.insert` before returning after commit.
Expiry release and the edit each increment the version and emit an event, in the
same transaction with the same time read. An unexpired hold still blocks edits.
Application exceptions carry descriptive messages without protocol-specific error
representations; `GlobalExceptionHandler` maps them to HTTP errors.

`ReserveListing.execute(Command)` locks the listing, reads application-clock time,
and creates an `ACTIVE` reservation with a 15-minute hold when the listing is
`AVAILABLE`. The buyer identity comes from the entrypoint through `X-User-Id`. In one
transaction it inserts through `ReservationRepository.insert`, changes the listing
to `RESERVED` with an incremented version and updated timestamp, and inserts a
snapshot event. The result contains the committed reservation and its expiry.
Missing listings raise `NotFoundException`; unavailable listings raise
`ConflictException`.

For a `RESERVED` listing, `ReservationRepository.findActiveBy(listingId)` returns its
persisted `ACTIVE` hold, including one whose expiry has passed. A retry by that
hold's buyer strictly before expiry returns the original reservation without
extending it, changing the listing or inserting another event. Other buyers are
rejected while the hold is unexpired. At or after expiry, the old hold is marked
`EXPIRED` and the listing is released before creating a new hold for either buyer.
Release and reservation each advance the listing version and emit an event, all
in the same transaction. A `RESERVED` listing without an active hold violates the
state invariant and raises `IllegalStateException`. The flow switches on listing
status and delegates creation, retries and sold-listing rejection to private methods.
The repository interface requires the caller to hold the listing lock in the
same transaction. PostgreSQL adapters provide locking and uniqueness enforcement;
the Spring transaction adapter provides commit and rollback. Broader race tests
remain T22.

`CancelReservation.execute(Command)` targets a reservation ID and listing ID,
with buyer identity supplied through the entrypoint's `X-User-Id` header. In one
transaction it locks the listing, requires `RESERVED` status, reads its current `ACTIVE` hold,
and checks the requested reservation ID and buyer before reading the application
clock and requiring the hold to be unexpired. A stale reservation ID raises
`ConflictException`, even when the newer hold belongs to the same buyer; an
incorrect buyer raises `ForbiddenException`. Listings that are not reserved and
holds at or after expiry raise `ConflictException`. A missing listing raises
`NotFoundException`; a reserved listing without an active hold raises
`IllegalStateException`.

Successful cancellation updates the hold to `CANCELLED`, changes the listing to
`AVAILABLE` at its next version, and inserts a snapshot event atomically. Both
updated timestamps and the event occurrence time use the same post-lock time;
the hold's original creation, reservation and expiry times remain unchanged.
The result contains the cancelled reservation after commit. A matching, authorized
request at or after expiry returns `null` from the transaction callback after
expiry writes. Once cleanup commits, the flow raises `ConflictException`.
Stale IDs and incorrect buyers perform no writes and cannot release a newer hold.

`Listing.reserve(now)` transitions `AVAILABLE` to `RESERVED`, and
`Listing.release(now)` transitions `RESERVED` to `AVAILABLE`. Each returns a new
snapshot with an incremented version and `updatedAt` set to the supplied time,
preserving all other fields. Invalid source states raise `IllegalStateException`;
version overflow raises `ArithmeticException`. Reservation and cancellation flows
use these methods after their business checks and supply application-clock post-lock
time as an `OffsetDateTime` at UTC. Transaction, authorization, expiry and event
persistence remain in the flows.

Reservation expiry compares instants inclusively, including when offsets differ.

`Reservation.cancel(now)` transitions an `ACTIVE` hold to `CANCELLED` and sets
`updatedAt`, preserving its identities, creation time, reservation time and expiry.
Other source statuses raise `IllegalStateException`. The cancellation flow checks
buyer authorization and expiry before calling this method, and persists the new
snapshot together with the released listing and event.

`CompleteSale.execute(Command)` is assumed to be triggered after payment is
confirmed for a reservation. The command contains only reservation and listing
IDs; it carries no seller identity and the flow performs no seller authorization
check. Payment processing and the completion trigger are external assumptions.
No payment confirmation event consumer is required, including in T27.

In one transaction, the flow locks the listing, requires `RESERVED` status, reads
its current `ACTIVE` hold through `ReservationRepository.findActiveBy(listingId)`,
and checks the supplied reservation ID. Only then does it read the application
clock for the completion timestamps. The matching active hold can complete even
at or after its expiry deadline, provided the listing is still reserved for it.
Missing listings raise `NotFoundException`; stale reservation IDs and unreserved
listings raise `ConflictException`. A reserved listing without an active hold raises
`IllegalStateException`. Stale IDs and unreserved listings perform no writes.

Successful completion uses `Listing.sell(now)` to create a `SOLD` revision and
`Reservation.complete(now)` to create a `COMPLETED` snapshot. These methods require
`RESERVED` and `ACTIVE` source states, respectively, and reject other states with
`IllegalStateException`. The listing version increments with overflow protection;
other listing fields and original hold times and identities are preserved. The
flow updates the reservation and listing, then inserts the listing snapshot event,
all in the same transaction. Both updated timestamps and event occurrence time
share the post-lock time. The result contains the completed reservation after
commit. Completion does not perform expiry cleanup. The listing lock serializes
completion with release: completion succeeds if it locks the matching active hold
first; once the hold has been released or replaced, completion is rejected.

`Reservation.expire(now)` transitions an `ACTIVE` hold to `EXPIRED`, preserving
its identities and original hold times. Other source states raise
`IllegalStateException`; the application checks the expiry boundary before calling
it. The shared `ReservationExpiration` helper runs within the caller's transaction
under the listing lock. At or after expiry it updates the hold, releases the
listing through `Listing.release(now)`, and inserts the release snapshot event.
The helper returns `true` after expiry writes and `false` before expiry without
writes. Reserve and update flows reconstruct the released snapshot through the
pure `Listing.release(now)` transition to continue from its next version; this
adds no persistence operations. The cancellation flow uses the boolean to
report expiry after commit. All callers supply post-lock time.

`ExpireReservations.execute(Command)` processes a validated positive batch limit
independently of scheduling. One transaction claims and processes the whole bounded
batch.
`ReservationRepository.findExpiredForUpdateSkipLocked(expiresAtUpperBound, limit)`
claims up to that many reserved listings with expired active holds, considering
expiry then listing ID order and skipping listing rows locked by other workers.
The adapter joins eligible listing/reservation pairs in one statement, locks both
rows and maps them to `ExpiringReservation`. It retains the locks until the caller's
transaction ends. Concurrently superseded holds can be omitted from this batch
and reconsidered by a later query. Listings without matching active expired holds
are excluded.

The processor reads fresh application-clock time for each returned reservation,
rechecks expiry, and uses the shared helper to write state and event changes.
A newer unexpired hold is left unchanged. The batch uses sequential `forEach`
iteration and ignores the helper's per-item return value. The result reports the
number of processed reservations, including any left unchanged. Selection, all
writes and outbox inserts commit together; any failure propagates and rolls back the entire batch. Other workers can claim
unlocked listings without waiting for this batch's row locks. The T28 scheduler
invokes this flow once per tick. The T20 adapter tests verify status and expiry
filtering, ordering,
bounded claims, listing and reservation lock retention, and skipping locked rows
in either table. Full competing-worker and business-flow race
coverage and whole-batch rollback verification remain T22. The flow tests verify the interface contract and
transaction boundaries without a database.

Spring registers one `Clock.systemUTC()` bean through `ClockConfiguration`.
`CreateListing`, `ExpireReservations`, `ReserveListing`, `UpdateListing`,
`CancelReservation` and `CompleteSale` receive this clock by constructor injection and read `clock.instant()`
when they need current time. The expiration batch requires a transaction to retain
its claimed locks and commit all changes together. Expiry decisions use fresh clock
reads after the listing locks are acquired. Tests supply controllable clocks to
check expiry boundaries and call order. Each application instance uses its own
system time; synchronized server clocks are assumed, and small clock differences
are accepted.
`Reservation.hasExpiredAt(now)` returns true at or after `expiresAt`, regardless
of persisted status; flows must also check status and caller authorization.

The implementation plan and architecture diagrams are in [features/initial](features/initial/TASKS.md).
