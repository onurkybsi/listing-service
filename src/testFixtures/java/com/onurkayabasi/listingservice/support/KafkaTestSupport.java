package com.onurkayabasi.listingservice.support;

import static java.util.concurrent.TimeUnit.SECONDS;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import tools.jackson.databind.json.JsonMapper;

public final class KafkaTestSupport {
  private final JsonMapper mapper;
  private final KafkaListenerEndpointRegistry registry;
  private final KafkaTemplate<Object, Object> template;

  KafkaTestSupport(
      JsonMapper mapper,
      KafkaListenerEndpointRegistry registry,
      KafkaTemplate<Object, Object> template) {
    this.mapper = mapper;
    this.registry = registry;
    this.template = template;
  }

  public void send(String topic, String key, Object event)
      throws InterruptedException, ExecutionException, TimeoutException {
    template.send(topic, key, mapper.writeValueAsBytes(event)).get(10, SECONDS);
  }

  public void startListener(String id, int partitions) {
    var listener = registry.getListenerContainer(id);
    listener.start();
    ContainerTestUtils.waitForAssignment(listener, partitions);
  }

  public void stopListener(String id) {
    registry.getListenerContainer(id).stop();
  }
}
