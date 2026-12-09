package com.onurkayabasi.listingservice.support;

import java.io.IOException;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.Network;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

@TestConfiguration(proxyBeanMethods = false)
@Import(InfrastructureTestConfiguration.class)
@ImportAutoConfiguration({KafkaAutoConfiguration.class, JacksonAutoConfiguration.class})
final class KafkaTestConfiguration {
  private KafkaTestConfiguration() {}

  @Bean(destroyMethod = "stop")
  @SuppressWarnings("resource") // Bean destroy stops the container.
  static KafkaContainer kafka(Network network) throws IOException, InterruptedException {
    var kafka =
        new KafkaContainer("apache/kafka:4.1.1")
            .withNetwork(network)
            .withListener("kafka:19092")
            .withCopyFileToContainer(
                MountableFile.forHostPath("infrastructure/kafka/init-topics.sh"),
                "/configuration/init-topics.sh");
    try {
      kafka.start();
      var initialization =
          kafka.execInContainer("/bin/sh", "/configuration/init-topics.sh", "kafka:19092");
      assert initialization.getExitCode() == 0;
      return kafka;
    } catch (IOException | InterruptedException ex) {
      kafka.stop();
      throw ex;
    }
  }

  @Bean
  static DynamicPropertyRegistrar kafkaProperties(KafkaContainer kafka) {
    return registry -> registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
  }

  @Bean
  static KafkaTestSupport kafkaTestSupport(
      JsonMapper mapper,
      KafkaListenerEndpointRegistry registry,
      KafkaTemplate<Object, Object> template) {
    return new KafkaTestSupport(mapper, registry, template);
  }
}
