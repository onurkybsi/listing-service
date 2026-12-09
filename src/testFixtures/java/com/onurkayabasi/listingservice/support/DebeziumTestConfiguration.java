package com.onurkayabasi.listingservice.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@TestConfiguration(proxyBeanMethods = false)
final class DebeziumTestConfiguration {
  private DebeziumTestConfiguration() {}

  // The initializer dependency ensures Flyway has migrated before Connect can resume a connector.
  @Bean(destroyMethod = "stop")
  @SuppressWarnings("resource") // Bean destroy stops the container.
  static GenericContainer<?> connect(
      Network network,
      PostgreSQLContainer postgres,
      KafkaContainer kafka,
      FlywayMigrationInitializer migrations,
      JsonMapper mapper)
      throws IOException, InterruptedException {
    var connect =
        new GenericContainer<>("quay.io/debezium/connect:3.3.1.Final")
            .withNetwork(network)
            .withNetworkAliases("connect")
            .dependsOn(postgres, kafka)
            .withCopyFileToContainer(
                MountableFile.forHostPath("infrastructure/connect/register.sh"),
                "/configuration/register.sh")
            .withCopyToContainer(
                connectorConfiguration(postgres, mapper), "/configuration/outbox.json")
            .withEnv("BOOTSTRAP_SERVERS", "kafka:19092")
            .withEnv("GROUP_ID", "listing-service-e2e")
            .withEnv("CONFIG_STORAGE_TOPIC", "connect-configs")
            .withEnv("OFFSET_STORAGE_TOPIC", "connect-offsets")
            .withEnv("STATUS_STORAGE_TOPIC", "connect-status")
            .withEnv("CONFIG_STORAGE_REPLICATION_FACTOR", "1")
            .withEnv("OFFSET_STORAGE_REPLICATION_FACTOR", "1")
            .withEnv("STATUS_STORAGE_REPLICATION_FACTOR", "1")
            .withExposedPorts(8083)
            .waitingFor(Wait.forHttp("/connectors"));
    try {
      connect.start();
      var registration = connect.execInContainer("/bin/sh", "/configuration/register.sh");
      assert registration.getExitCode() == 0;
      return connect;
    } catch (IOException | InterruptedException ex) {
      connect.stop();
      throw ex;
    }
  }

  private static Transferable connectorConfiguration(
      PostgreSQLContainer postgres, JsonMapper mapper) throws IOException {
    var config =
        (ObjectNode)
            mapper.readTree(Files.readString(Path.of("infrastructure/connect/outbox.json")));
    config.put("database.user", postgres.getUsername());
    config.put("database.password", postgres.getPassword());
    config.put("database.dbname", postgres.getDatabaseName());
    return Transferable.of(mapper.writeValueAsString(config));
  }
}
