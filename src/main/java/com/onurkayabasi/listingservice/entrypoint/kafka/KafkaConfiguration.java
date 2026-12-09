package com.onurkayabasi.listingservice.entrypoint.kafka;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.usecase.RecordFailedEvent;
import java.util.Map;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

/** Shares retry and failure recovery across listeners while configuring each event type locally. */
@Configuration(proxyBeanMethods = false)
@SuppressWarnings("java:S7178")
final class KafkaConfiguration { // NOSONAR
  @Bean
  static ConcurrentKafkaListenerContainerFactory<String, ListingChangedEvent>
      listingChangedKafkaListenerContainerFactory(
          ConsumerFactory<?, ?> consumers,
          JsonMapper mapper,
          CommonErrorHandler kafkaErrorHandler) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, ListingChangedEvent>();
    factory.setConsumerFactory(
        new DefaultKafkaConsumerFactory<>(
            consumers.getConfigurationProperties(),
            StringDeserializer::new,
            () -> new JacksonJsonDeserializer<>(ListingChangedEvent.class, mapper, false)));
    factory.setCommonErrorHandler(kafkaErrorHandler);
    factory.setAutoStartup(true);
    return factory;
  }

  @Bean
  static CommonErrorHandler kafkaErrorHandler(
      RecordFailedEvent<Object> recordFailure,
      @Value("${kafka.max-retries:3}") long maxRetries,
      @Value("${kafka.retry-delay-ms:1000}") long retryDelay) {
    var recoverer = new FailedEventRecoverer(recordFailure);
    var retry = new DefaultErrorHandler(recoverer, new FixedBackOff(retryDelay, maxRetries));
    retry.setClassifications(Map.of(RetryableException.class, true), false);
    retry.setResetStateOnRecoveryFailure(false);
    return retry;
  }
}
