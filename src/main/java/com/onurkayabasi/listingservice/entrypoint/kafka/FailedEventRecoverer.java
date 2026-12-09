package com.onurkayabasi.listingservice.entrypoint.kafka;

import static org.springframework.core.NestedExceptionUtils.getMostSpecificCause;

import com.onurkayabasi.listingservice.usecase.RecordFailedEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;

final class FailedEventRecoverer implements ConsumerRecordRecoverer {
  private final RecordFailedEvent<Object> recordFailure;

  FailedEventRecoverer(RecordFailedEvent<Object> recordFailure) {
    this.recordFailure = recordFailure;
  }

  @Override
  public void accept(ConsumerRecord<?, ?> record, Exception exception) {
    recordFailure.execute(
        new RecordFailedEvent.Command<>(
            record.value(), record.topic(), getMostSpecificCause(exception)));
  }
}
