package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import java.util.function.BiFunction;

/** Directly retries a selected failed event once, preserving its original contract identity. */
public final class RetryFailedEvent<T, R> {
  private final BiFunction<String, T, R> eventProcessor;

  /**
   * Processor selected for the original topic; it must propagate failures instead of recording
   * them.
   */
  RetryFailedEvent(BiFunction<String, T, R> eventProcessor) {
    this.eventProcessor = eventProcessor;
  }

  /**
   * Returns the processing outcome or propagates the failure to the operator entrypoint. Retains
   * the original failure record and performs no publication, scheduling or acknowledgment.
   */
  public Result<R> execute(Command<T> command) {
    var failure = command.failure();
    return new Result<>(eventProcessor.apply(failure.originalTopic(), failure.event()));
  }

  /** Record decoded and validated against its original topic by the operator entrypoint. */
  public record Command<T>(FailedEvent<T> failure) {}

  /** Actual processing outcome, such as applied or already superseded for listing events. */
  public record Result<R>(R outcome) {}
}
