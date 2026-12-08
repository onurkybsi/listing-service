package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class RetryFailedEventTest {
  @Mock private BiFunction<String, String, IndexingResult> eventProcessor;
  @InjectMocks private RetryFailedEvent<String, IndexingResult> underTest;

  @ParameterizedTest
  @MethodSource("outcomes")
  void should_ReturnActualOutcome_When_ProcessingSucceeds(IndexingResult outcome) {
    // given
    var failure = new FailedEvent<>("original event", "listing-changed.v1", "Original failure");
    when(eventProcessor.apply(anyString(), any())).thenReturn(outcome);

    // when
    var actual = underTest.execute(new RetryFailedEvent.Command<>(failure));

    // then
    var expected = new RetryFailedEvent.Result<>(outcome);
    assertThat(actual).isEqualTo(expected);
    assertThat(failure.error()).isEqualTo("Original failure");
    verify(eventProcessor).apply("listing-changed.v1", "original event");
    verifyNoMoreInteractions(eventProcessor);
  }

  @ParameterizedTest
  @ValueSource(strings = {"listing-changed.v2", "payment-completed.v1"})
  void should_PreserveOriginalTopic_When_Retrying(String topic) {
    // given
    var failure = new FailedEvent<>("original event", topic, "Original failure");
    when(eventProcessor.apply(anyString(), any())).thenReturn(new IndexingResult.Applied());

    // when
    underTest.execute(new RetryFailedEvent.Command<>(failure));

    // then
    verify(eventProcessor).apply(topic, "original event");
    verifyNoMoreInteractions(eventProcessor);
  }

  @ParameterizedTest
  @MethodSource("failures")
  void should_PropagateFailureWithoutRecordingOrRetrying_When_ProcessingFails(
      RuntimeException failure) {
    // given
    var record = new FailedEvent<>("original event", "listing-changed.v1", "Original failure");
    when(eventProcessor.apply(anyString(), any())).thenThrow(failure);

    // when
    var actual = catchThrowable(() -> underTest.execute(new RetryFailedEvent.Command<>(record)));

    // then
    assertThat(actual).isSameAs(failure);
    verify(eventProcessor).apply("listing-changed.v1", "original event");
    verifyNoMoreInteractions(eventProcessor);
  }

  private static Stream<IndexingResult> outcomes() {
    return Stream.of(new IndexingResult.Applied(), new IndexingResult.DuplicateOrOlder());
  }

  private static Stream<RuntimeException> failures() {
    return Stream.of(
        new PermanentException("Mapping still invalid"),
        new RetryableException("Unavailable"),
        new IllegalStateException("Unexpected failure"));
  }
}
