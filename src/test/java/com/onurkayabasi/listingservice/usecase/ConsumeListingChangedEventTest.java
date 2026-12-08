package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingSearchProjection;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ConsumeListingChangedEventTest {
  @Mock private ListingSearchRepository listingSearchRepository;
  @InjectMocks private ConsumeListingChangedEvent underTest;

  @ParameterizedTest
  @EnumSource(ListingStatus.class)
  void should_ApplyFullSnapshotWithListingIdentityAndVersion_When_EventHasAnyAvailability(
      ListingStatus status) {
    // given
    var event = event(status);
    when(listingSearchRepository.apply(any(), anyLong())).thenReturn(new IndexingResult.Applied());

    // when
    underTest.execute(new ConsumeListingChangedEvent.Command(event));

    // then
    var expected =
        new ListingSearchProjection(
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            "Mountain bike",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            status);
    verify(listingSearchRepository).apply(expected, 7);
    verifyNoMoreInteractions(listingSearchRepository);
  }

  @Test
  void should_CompleteSuccessfully_When_IndexReportsDuplicateOrOlder() {
    // given
    var event = event(ListingStatus.AVAILABLE);
    when(listingSearchRepository.apply(any(), anyLong()))
        .thenReturn(new IndexingResult.DuplicateOrOlder());

    // when
    underTest.execute(new ConsumeListingChangedEvent.Command(event));

    // then
    verifyAttempt(event);
  }

  @Test
  void should_PropagateFailure_When_IndexThrowsException() {
    // given
    var event = event(ListingStatus.AVAILABLE);
    var failure = new IllegalStateException("Index unavailable");
    when(listingSearchRepository.apply(any(), anyLong())).thenThrow(failure);

    // when
    var actual =
        catchThrowable(() -> underTest.execute(new ConsumeListingChangedEvent.Command(event)));

    // then
    assertThat(actual).isSameAs(failure);
    verifyAttempt(event);
  }

  private static ListingChangedEvent event(ListingStatus status) {
    return new ListingChangedEvent(
        UUID.fromString("00000000-0000-0000-0000-000000000001"),
        Instant.parse("2026-03-01T10:00:00Z"),
        new ListingChangedEvent.Payload(
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            7,
            "Mountain bike",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            status));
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
    verify(listingSearchRepository).apply(expected, payload.version());
    verifyNoMoreInteractions(listingSearchRepository);
  }
}
