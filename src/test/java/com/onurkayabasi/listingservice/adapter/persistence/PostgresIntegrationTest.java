package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.ZoneOffset.UTC;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Shared database lifecycle and locking helpers for the adapter-specific integration test
 * subclasses.
 */
@SpringJUnitConfig(PostgresIntegrationTest.DatabaseConfiguration.class)
@TestPropertySource("classpath:application.properties")
@Tag("database")
abstract class PostgresIntegrationTest {
  @Autowired DSLContext dsl;
  @Autowired private PostgreSQLContainer postgres;
  @Autowired PlatformTransactionManager transactionManager;

  @BeforeEach
  void clearDatabase() {
    dsl.execute("TRUNCATE reservation, outbox_event, failed_event, listing");
  }

  Connection connection(boolean autoCommit) throws Exception {
    var connection =
        DriverManager.getConnection(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    connection.setAutoCommit(autoCommit);
    return connection;
  }

  static void tryLockingListing(Connection connection, UUID id) throws Exception {
    try (var statement =
        connection.prepareStatement("SELECT id FROM listing WHERE id = ? FOR UPDATE NOWAIT")) {
      statement.setObject(1, id);
      try (var rows = statement.executeQuery()) {
        assert rows.next();
      }
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  @EnableAutoConfiguration
  @Import({
    ListingRepositoryJooqImpl.class,
    ReservationRepositoryJooqImpl.class,
    OutboxRepositoryJooqImpl.class,
    FailedEventRepositoryJooqImpl.class,
    TransactionalExecutorSpringImpl.class
  })
  static final class DatabaseConfiguration {
    @Bean
    static Clock clock() {
      return Clock.fixed(NOW, UTC);
    }

    @Bean
    static DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
      return registry -> {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
      };
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    static PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:18");
    }
  }
}
