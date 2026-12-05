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

Spotless formats Java sources with google-java-format's four-space AOSP style,
including import cleanup. It also removes trailing whitespace and ensures a final
newline in the Gradle build scripts, properties and version catalog. Formatting
checks run automatically as part of `check` and `build`.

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

The implementation plan and architecture diagrams are in [features/initial](features/initial/TASKS.md).
