package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import java.util.function.BiFunction;

/** Retries once using the original topic and retains the failure record. */
public final class RetryFailedEvent<T, R> {
  private final BiFunction<String, T, R> eventProcessor;

  /** The processor must propagate failures without recording them again. */
  RetryFailedEvent(BiFunction<String, T, R> eventProcessor) {
    this.eventProcessor = eventProcessor;
  }

  /** Propagates failures without republishing or acknowledging the event. */
  public Result<R> execute(Command<T> command) {
    var failure = command.failure();
    return new Result<>(eventProcessor.apply(failure.originalTopic(), failure.event()));
  }

  /** The entrypoint must decode the event using its original topic. */
  public record Command<T>(FailedEvent<T> failure) {}

  public record Result<R>(R outcome) {}
}
