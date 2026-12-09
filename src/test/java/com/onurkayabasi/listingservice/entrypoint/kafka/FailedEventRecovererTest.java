package com.onurkayabasi.listingservice.entrypoint.kafka;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.usecase.RecordFailedEvent;
import java.io.IOException;
import java.util.stream.Stream;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

@ExtendWith(MockitoExtension.class)
final class FailedEventRecovererTest {
  @Mock private RecordFailedEvent<Object> recordFailure;
  @InjectMocks private FailedEventRecoverer underTest;

  @ParameterizedTest
  @MethodSource("processingFailures")
  void should_RecordFailedEventWithMostSpecificCause_When_ProcessingFailureIsWrapped(
      Throwable failure) {
    // given
    var event = ListingChangedEvent.from(randomUUID(), listing(randomUUID()));
    var record = record(event);

    // when
    underTest.accept(
        record,
        new ListenerExecutionFailedException("delivery", new IllegalStateException(failure)));

    // then
    var expected = new RecordFailedEvent.Command<Object>(event, record.topic(), failure);
    verify(recordFailure).execute(expected);
  }

  @Test
  void should_PropagateFailure_When_RecordingFails() {
    // given
    var event = ListingChangedEvent.from(randomUUID(), listing(randomUUID()));
    var record = record(event);
    var failure = new IllegalStateException("insert failed");
    doThrow(failure).when(recordFailure).execute(any());

    // when
    var actual =
        catchThrowable(() -> underTest.accept(record, new PermanentException("mapping rejected")));

    // then
    assertThat(actual).isSameAs(failure);
    verify(recordFailure).execute(any());
  }

  private static Stream<Throwable> processingFailures() {
    return Stream.of(
        new PermanentException("mapping rejected"),
        new RetryableException("temporary"),
        new IllegalArgumentException("unexpected"),
        new IOException("checked failure"),
        new AssertionError("error diagnostic"));
  }

  private static ConsumerRecord<String, ListingChangedEvent> record(ListingChangedEvent event) {
    return new ConsumerRecord<>(
        "listing-changed.v1", 0, 12L, event.payload().id().toString(), event);
  }
}
