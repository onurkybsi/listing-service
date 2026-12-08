package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.port.FailedEventRepository;

public final class RecordFailedEvent<T> {
  private final FailedEventRepository failedEventRepository;

  RecordFailedEvent(FailedEventRepository failedEventRepository) {
    this.failedEventRepository = failedEventRepository;
  }

  /**
   * Completes only after durable recording; persistence failures propagate. The caller owns
   * exception classification, retries and acknowledgment.
   */
  public void execute(Command<T> command) {
    failedEventRepository.insert(
        new FailedEvent<>(command.event(), command.originalTopic(), command.failure().toString()));
  }

  public record Command<T>(T event, String originalTopic, RuntimeException failure) {}
}
