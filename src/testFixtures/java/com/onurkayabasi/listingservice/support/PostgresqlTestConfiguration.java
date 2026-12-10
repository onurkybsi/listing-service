package com.onurkayabasi.listingservice.support;

import org.jooq.DSLContext;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jooq.autoconfigure.JooqAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.Network;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
@Import({
  AdjustableClockTestConfiguration.class,
  FixedClockTestConfiguration.class,
  InfrastructureTestConfiguration.class
})
@ImportAutoConfiguration({
  DataSourceAutoConfiguration.class,
  DataSourceTransactionManagerAutoConfiguration.class,
  FlywayAutoConfiguration.class,
  JacksonAutoConfiguration.class,
  JooqAutoConfiguration.class,
  TransactionAutoConfiguration.class
})
final class PostgresqlTestConfiguration {
  private PostgresqlTestConfiguration() {}

  @Bean(initMethod = "start", destroyMethod = "stop")
  @SuppressWarnings("resource") // Bean destroy stops the container.
  static PostgreSQLContainer postgres(Network network) {
    return new PostgreSQLContainer("postgres:18")
        .withNetwork(network)
        .withNetworkAliases("postgres")
        .withCommand("postgres", "-c", "wal_level=logical");
  }

  @Bean
  static DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
    return registry -> {
      registry.add("spring.datasource.url", postgres::getJdbcUrl);
      registry.add("spring.datasource.username", postgres::getUsername);
      registry.add("spring.datasource.password", postgres::getPassword);
    };
  }

  @Bean
  static PostgresqlTestSupport postgresqlTestSupport(
      DSLContext dsl, PostgreSQLContainer postgres, PlatformTransactionManager transactionManager) {
    return new PostgresqlTestSupport(dsl, postgres, transactionManager);
  }
}
