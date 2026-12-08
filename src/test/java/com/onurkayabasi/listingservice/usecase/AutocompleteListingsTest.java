package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.domain.ListingSearchProjection;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class AutocompleteListingsTest {
  @Mock private ListingSearchRepository listingSearchRepository;
  @InjectMocks private AutocompleteListings underTest;

  @Test
  void should_ReturnMatchingProjectionsInOrder_When_SearchFindsListings() {
    // given
    var command = new AutocompleteListings.Command("mount", 2);
    var listings =
        List.of(
            new ListingSearchProjection(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "Mountain bike",
                "Used once",
                12345,
                Currency.getInstance("EUR"),
                ListingStatus.AVAILABLE),
            new ListingSearchProjection(
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                "Mountaineering boots",
                "Size 42",
                6500,
                Currency.getInstance("EUR"),
                ListingStatus.AVAILABLE));
    when(listingSearchRepository.autocomplete(anyString(), anyInt())).thenReturn(listings);

    // when
    var actual = underTest.execute(command);

    // then
    var expected = new AutocompleteListings.Result(listings);
    assertThat(actual).isEqualTo(expected);
    verify(listingSearchRepository).autocomplete("mount", 2);
    verifyNoMoreInteractions(listingSearchRepository);
  }

  @Test
  void should_ReturnEmptyResults_When_SearchFindsNoListings() {
    // given
    var command = new AutocompleteListings.Command("mountan", 10);
    when(listingSearchRepository.autocomplete(anyString(), anyInt())).thenReturn(List.of());

    // when
    var actual = underTest.execute(command);

    // then
    var expected = new AutocompleteListings.Result(List.of());
    assertThat(actual).isEqualTo(expected);
    verify(listingSearchRepository).autocomplete("mountan", 10);
    verifyNoMoreInteractions(listingSearchRepository);
  }

  @Test
  void should_PropagateFailure_When_SearchFails() {
    // given
    var command = new AutocompleteListings.Command("mount", 10);
    var failure = new IllegalStateException("Search unavailable");
    when(listingSearchRepository.autocomplete(anyString(), anyInt())).thenThrow(failure);

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual).isSameAs(failure);
    verify(listingSearchRepository).autocomplete("mount", 10);
    verifyNoMoreInteractions(listingSearchRepository);
  }
}
