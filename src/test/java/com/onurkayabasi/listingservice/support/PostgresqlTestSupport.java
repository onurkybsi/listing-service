package com.onurkayabasi.listingservice.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.jooq.DSLContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class PostgresqlTestSupport {
  private final DSLContext dsl;
  private final PostgreSQLContainer postgres;
  private final PlatformTransactionManager transactionManager;

  PostgresqlTestSupport(
      DSLContext dsl, PostgreSQLContainer postgres, PlatformTransactionManager transactionManager) {
    this.dsl = dsl;
    this.postgres = postgres;
    this.transactionManager = transactionManager;
  }

  public DSLContext dslContext() {
    return dsl;
  }

  public TransactionTemplate transactionTemplate() {
    return new TransactionTemplate(transactionManager);
  }

  public Connection connection(boolean autoCommit) throws SQLException {
    var connection =
        DriverManager.getConnection(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    try {
      connection.setAutoCommit(autoCommit);
      return connection;
    } catch (SQLException failure) {
      try {
        connection.close();
      } catch (SQLException closeFailure) {
        failure.addSuppressed(closeFailure);
      }
      throw failure;
    }
  }

  public void clearDatabase() {
    dsl.execute("TRUNCATE reservations, outbox, failed_events, listings");
  }

  public static void tryLockingListing(Connection connection, UUID id) throws SQLException {
    try (var statement =
        connection.prepareStatement("SELECT id FROM listings WHERE id = ? FOR UPDATE NOWAIT")) {
      statement.setObject(1, id);
      try (var rows = statement.executeQuery()) {
        assertThat(rows.next()).isTrue();
      }
    }
  }
}
