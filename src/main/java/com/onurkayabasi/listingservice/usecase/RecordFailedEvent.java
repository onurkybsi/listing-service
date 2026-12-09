package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.port.FailedEventRepository;

public final class RecordFailedEvent<T> {
  private final FailedEventRepository failedEventRepository;

  RecordFailedEvent(FailedEventRepository failedEventRepository) {
    this.failedEventRepository = failedEventRepository;
  }

  public void execute(Command<T> command) {
    failedEventRepository.insert(
        new FailedEvent<>(command.event(), command.originalTopic(), command.failure().toString()));
  }

  /** Original event and topic, with the throwable used only to produce diagnostic text. */
  public record Command<T>(T event, String originalTopic, Throwable failure) {}
}
