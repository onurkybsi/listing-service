package com.onurkayabasi.listingservice.entrypoint.kafka;

import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitConfig(KafkaIntegrationTest.Configuration.class)
abstract class KafkaIntegrationTest {
  @Autowired private JsonMapper mapper;
  @Autowired KafkaListenerEndpointRegistry registry;
  @Autowired private KafkaTemplate<Object, Object> template;

  void send(String topic, String key, Object event) throws Exception {
    template.send(topic, key, mapper.writeValueAsBytes(event)).get();
  }

  @TestConfiguration(proxyBeanMethods = false)
  @EnableKafka
  static final class Configuration {
    @Bean
    static ConsumerFactory<Object, Object> consumerFactory(EmbeddedKafkaBroker broker) {
      return new DefaultKafkaConsumerFactory<>(
          Map.of(
              ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
              broker.getBrokersAsString(),
              ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
              StringDeserializer.class,
              ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
              ByteArrayDeserializer.class,
              ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,
              false,
              ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
              "earliest"));
    }

    @Bean
    static JsonMapper jsonMapper() {
      return JsonMapper.builder().findAndAddModules().build();
    }

    @Bean
    static KafkaTemplate<Object, Object> kafkaTemplate(EmbeddedKafkaBroker broker) {
      return new KafkaTemplate<>(
          new DefaultKafkaProducerFactory<>(
              Map.of(
                  ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                  ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                  ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class)));
    }
  }
}
