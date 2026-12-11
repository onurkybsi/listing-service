# Listing Service

An experimental service built to explore reliable PostgreSQL-to-Elasticsearch
synchronization and reservation handling under high contention. Listing updates and
competing buyers’ reservation requests serve as practical examples of these problems.

The project focuses on two questions:

- **How can PostgreSQL changes reliably reach Elasticsearch?** Listing changes and
  outbox events are committed in the same database transaction. Debezium forwards
  the events to Kafka, and a consumer applies versioned listing snapshots to
  Elasticsearch. This flow explores eventual consistency, retries, and protection
  against duplicate or out-of-order events.
- **How can many buyers compete for one listing safely?** PostgreSQL remains the
  source of truth for reservations, even when search results are stale. The project
  explores row locking and optimistic concurrency control, along with reservation
  retries, cancellation, and expiration.

The service is a learning and experimentation project, with scope centered on
these consistency and concurrency problems rather than a complete marketplace.

## Tech Stack

- Java 27, Spring Boot 4.2, Gradle Kotlin DSL
- PostgreSQL 18, Flyway, jOOQ
- Kafka, Debezium transactional outbox, Elasticsearch
- JUnit 5, Testcontainers, Gatling

## Getting Started

### Prerequisites

- JDK 27
- Docker with Docker Compose v2
- Gradle wrapper included; no separate Gradle installation required

### Run locally

From the repository root, run:

```bash
./run-local.sh
```

The script starts infrastructure, waits for the application and its migrations,
then starts outbox delivery. It prints progress and the API address. Application
logs are in `build/local/application.log`. Press Ctrl+C to stop the application;
Docker services remain running. Stop them with `docker compose down`.

The Compose configuration is for local development, with supplied credentials and
security disabled for Kafka and search.

### Run tests

```bash
./gradlew test
./gradlew databaseTest elasticsearchTest kafkaTest e2eTest
./gradlew spotlessCheck
```

Docker is required for infrastructure tests and jOOQ generation during a clean build.
Run the reservation load test against an already-running dedicated test environment:

```bash
BUYERS=10 ROUNDS=100 ./gradlew loadTest
```

Gatling prints the HTML report location under `build/reports/gatling/`.

## Configuration

Override defaults through Spring configuration or environment variables.

| Property | Description | Default |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL` | PostgreSQL connection URL | `jdbc:postgresql://localhost:5432/listing_service` |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | Local database credentials | `listing_service` |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap address | `localhost:9092` |
| `ELASTICSEARCH_URL` | Elasticsearch address | `http://localhost:9200` |
| `SERVER_PORT` | HTTP port | `8080` |
| `kafka.max-retries` | Additional indexing attempts after the first failure | `3` |
| `scheduling.reservation-expiration.enabled` | Enable background reservation expiration | `true` |

Compose host ports can be changed through `POSTGRES_PORT`, `KAFKA_PORT`,
`CONNECT_PORT` and `ELASTICSEARCH_PORT`. Configuration defaults are in
[application.properties](src/main/resources/application.properties).

## API

- Base path: `/listings`
- Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- Contract: [openapi.yml](src/main/resources/static/openapi.yml)
- Operations: create, read and update listings; reserve and cancel reservations;
  autocomplete and fuzzy search.
- Writes require the trusted `X-User-Id` header. Authentication is not implemented.

## Events

- Publishes: `listing-changed.v1`, through the PostgreSQL outbox and Debezium.
- Consumes: `listing-changed.v1`, to apply versioned listing snapshots to Elasticsearch.
- Search is eventually consistent. PostgreSQL determines reservation availability;
  stale search results cannot authorize a reservation. Duplicate or older event
  versions do not overwrite newer indexed state.

## Dependencies

PostgreSQL, Kafka, Debezium Connect and Elasticsearch are provided by
[compose.yml](compose.yml). No other application services are required locally.
Architecture diagrams and the implementation plan are in
[features/initial](features/initial/TASKS.md).
