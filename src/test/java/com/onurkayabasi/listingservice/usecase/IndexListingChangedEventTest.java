package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class IndexListingChangedEventTest {
  @Mock private ListingSearchRepository listingSearchRepository;
  @InjectMocks private IndexListingChangedEvent underTest;

  @ParameterizedTest
  @EnumSource(ListingStatus.class)
  void should_ApplyFullSnapshot(ListingStatus status) {
    // given
    var event = event(status);
    when(listingSearchRepository.apply(any(), anyLong())).thenReturn(new IndexingResult.Applied());

    // when
    var actual = underTest.execute(new IndexListingChangedEvent.Command(event));

    // then
    var expected = new IndexingResult.Applied();
    assertThat(actual).isEqualTo(expected);
    var expectedListing =
        new ListingSearchProjection(
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            "Mountain bike",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            status);
    verify(listingSearchRepository).apply(expectedListing, 7);
    verifyNoMoreInteractions(listingSearchRepository);
  }

  @ParameterizedTest
  @MethodSource("outcomes")
  void should_ReturnActualOutcome_When_IndexCompletes(IndexingResult outcome) {
    // given
    var event = event(ListingStatus.AVAILABLE);
    when(listingSearchRepository.apply(any(), anyLong())).thenReturn(outcome);

    // when
    var actual = underTest.execute(new IndexListingChangedEvent.Command(event));

    // then
    assertThat(actual).isSameAs(outcome);
    verifyAttempt(event);
  }

  @ParameterizedTest
  @MethodSource("failures")
  void should_PropagateFailure_When_IndexThrows(RuntimeException failure) {
    // given
    var event = event(ListingStatus.SOLD);
    when(listingSearchRepository.apply(any(), anyLong())).thenThrow(failure);

    // when
    var actual =
        catchThrowable(() -> underTest.execute(new IndexListingChangedEvent.Command(event)));

    // then
    assertThat(actual).isSameAs(failure);
    verifyAttempt(event);
  }

  private void verifyAttempt(ListingChangedEvent event) {
    var payload = event.payload();
    var expected =
        new ListingSearchProjection(
            payload.id(),
            payload.title(),
            payload.description(),
            payload.price(),
            payload.currency(),
            payload.status());
    verify(listingSearchRepository).apply(expected, 7);
    verifyNoMoreInteractions(listingSearchRepository);
  }

  private static Stream<IndexingResult> outcomes() {
    return Stream.of(new IndexingResult.Applied(), new IndexingResult.DuplicateOrOlder());
  }

  private static Stream<RuntimeException> failures() {
    return Stream.of(
        new RetryableException("Unavailable"),
        new PermanentException("Invalid document"),
        new IllegalStateException("Unexpected failure"));
  }

  private static ListingChangedEvent event(ListingStatus status) {
    return new ListingChangedEvent(
        UUID.fromString("00000000-0000-0000-0000-000000000001"),
        OffsetDateTime.parse("2026-03-01T10:00:00Z"),
        new ListingChangedEvent.Payload(
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            7,
            "Mountain bike",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            status));
  }
}
