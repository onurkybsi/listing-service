package com.onurkayabasi.listingservice.adapter.persistence;

import com.onurkayabasi.listingservice.support.WithPostgresql;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringJUnitConfig
@TestPropertySource("classpath:application.properties")
@Tag("database")
@WithPostgresql
abstract class PostgresqlIntegrationTest {
  @Autowired DSLContext dsl;
  @Autowired private PostgreSQLContainer postgres;
  @Autowired PlatformTransactionManager transactionManager;

  @BeforeEach
  void clearDatabase() {
    dsl.execute("TRUNCATE reservations, outbox, failed_events, listings");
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
        connection.prepareStatement("SELECT id FROM listings WHERE id = ? FOR UPDATE NOWAIT")) {
      statement.setObject(1, id);
      try (var rows = statement.executeQuery()) {
        assert rows.next();
      }
    }
  }
}
