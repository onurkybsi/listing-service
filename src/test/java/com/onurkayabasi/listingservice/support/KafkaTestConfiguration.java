package com.onurkayabasi.listingservice.support;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

@TestConfiguration(proxyBeanMethods = false)
@ImportAutoConfiguration({KafkaAutoConfiguration.class, JacksonAutoConfiguration.class})
final class KafkaTestConfiguration {
  @Bean(initMethod = "start", destroyMethod = "stop")
  static KafkaContainer kafka() {
    return new KafkaContainer("apache/kafka:4.1.1");
  }

  @Bean
  static DynamicPropertyRegistrar kafkaProperties(KafkaContainer kafka) {
    return registry -> registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
  }

  @Bean
  static NewTopic listingChangedTopic() {
    return TopicBuilder.name("listing-changed.v1")
        .partitions(3)
        .replicas(1)
        .config(TopicConfig.RETENTION_MS_CONFIG, "604800000")
        .build();
  }

  @Bean
  static KafkaTestSupport kafkaTestSupport(
      JsonMapper mapper,
      KafkaListenerEndpointRegistry registry,
      KafkaTemplate<Object, Object> template) {
    return new KafkaTestSupport(mapper, registry, template);
  }
}
