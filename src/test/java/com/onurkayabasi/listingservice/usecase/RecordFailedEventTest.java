package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.port.FailedEventRepository;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class RecordFailedEventTest {
  @Mock private FailedEventRepository failedEventRepository;
  @InjectMocks private RecordFailedEvent<Object> underTest;

  @ParameterizedTest
  @MethodSource("events")
  void should_PreserveEventTopicAndDiagnostic_When_CallerRequestsRecording(
      Object event, String topic) {
    // given
    var failure = new PermanentException("Processing rejected");
    var command = new RecordFailedEvent.Command<>(event, topic, failure);

    // when
    underTest.execute(command);

    // then
    var expected = new FailedEvent<>(event, topic, failure.toString());
    verify(failedEventRepository).insert(expected);
    verifyNoMoreInteractions(failedEventRepository);
  }

  @ParameterizedTest
  @MethodSource("diagnosticFailures")
  void should_PreserveOriginalDiagnostic_When_FailureIsCheckedExceptionOrError(Throwable failure) {
    // given
    var command =
        new RecordFailedEvent.Command<Object>("Original event", "another-event.v1", failure);

    // when
    underTest.execute(command);

    // then
    var expected = new FailedEvent<>("Original event", "another-event.v1", failure.toString());
    verify(failedEventRepository).insert(expected);
  }

  @ParameterizedTest
  @MethodSource("recordingFailures")
  void should_PropagateFailureWithoutRetrying_When_DurableRecordingFails(RuntimeException failure) {
    // given
    var command =
        new RecordFailedEvent.Command<Object>(
            "Original event", "another-event.v1", new PermanentException("Processing rejected"));
    doThrow(failure).when(failedEventRepository).insert(any());

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual).isSameAs(failure);
    var expected =
        new FailedEvent<>("Original event", "another-event.v1", command.failure().toString());
    verify(failedEventRepository).insert(expected);
    verifyNoMoreInteractions(failedEventRepository);
  }

  private static Stream<Arguments> events() {
    var event =
        new ListingChangedEvent(
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            OffsetDateTime.parse("2026-03-01T10:00:00Z"),
            new ListingChangedEvent.Payload(
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                7,
                "Mountain bike",
                "Used once",
                12345,
                Currency.getInstance("EUR"),
                ListingStatus.SOLD));
    return Stream.of(
        Arguments.of(event, "listing-changed.v1"),
        Arguments.of(event, "listing-changed.v2"),
        Arguments.of("Another event type", "another-event.v1"));
  }

  private static Stream<Throwable> diagnosticFailures() {
    return Stream.of(new IOException("checked failure"), new AssertionError("error diagnostic"));
  }

  private static Stream<RuntimeException> recordingFailures() {
    return Stream.of(
        new RetryableException("Database unavailable"),
        new PermanentException("Persistence rejected"),
        new IllegalStateException("Unexpected persistence failure"));
  }
}
