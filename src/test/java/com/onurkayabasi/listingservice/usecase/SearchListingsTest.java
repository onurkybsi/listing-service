package com.onurkayabasi.listingservice.usecase;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.ListingSearchResult;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
final class SearchListingsTest {
  @Mock private ListingSearchRepository listingSearchRepository;
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
  @InjectMocks private SearchListings underTest;

  @BeforeEach
  void setUp() {
    logs.start();
    ((Logger) LoggerFactory.getLogger(SearchListings.class)).addAppender(logs);
  }

  @AfterEach
  void cleanUp() {
    ((Logger) LoggerFactory.getLogger(SearchListings.class)).detachAppender(logs);
    logs.stop();
  }

  @Nested
  final class Autocomplete {
    @Test
    void should_ReturnMatchingProjectionsInOrder_When_ListingsMatch() {
      // given
      var command = new SearchListings.Command("mount", 2, SearchListings.Type.AUTOCOMPLETE);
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
      when(listingSearchRepository.autocompleteSearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(listings, false));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(listings);
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).autocompleteSearch("mount", 2);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }

    @Test
    void should_ReturnEmptyResults_When_NoListingsMatch() {
      // given
      var command = new SearchListings.Command("mountan", 10, SearchListings.Type.AUTOCOMPLETE);
      when(listingSearchRepository.autocompleteSearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(List.of(), false));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(List.of());
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).autocompleteSearch("mountan", 10);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void should_LogWarningAndReturnMatches_When_ResultsArePartial(boolean empty) {
      // given
      var command = new SearchListings.Command("bike", 10, SearchListings.Type.AUTOCOMPLETE);
      var listings =
          empty
              ? List.<ListingSearchProjection>of()
              : List.of(ListingSearchProjection.from(listing(randomUUID())));
      when(listingSearchRepository.autocompleteSearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(listings, true));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(listings);
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).autocompleteSearch("bike", 10);
      assertThat(logs.list).hasSize(1);
      assertThat(logs.list.getFirst().getLevel()).isEqualTo(Level.WARN);
      assertThat(logs.list.getFirst().getFormattedMessage())
          .isEqualTo(
              "Incomplete listing search: type=AUTOCOMPLETE, returnedListings=" + listings.size());
    }

    @Test
    void should_PropagateFailure_When_SearchFails() {
      // given
      var command = new SearchListings.Command("mount", 10, SearchListings.Type.AUTOCOMPLETE);
      var failure = new IllegalStateException("Search unavailable");
      when(listingSearchRepository.autocompleteSearch(anyString(), anyInt())).thenThrow(failure);

      // when
      var actual = catchThrowable(() -> underTest.execute(command));

      // then
      assertThat(actual).isSameAs(failure);
      verify(listingSearchRepository).autocompleteSearch("mount", 10);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }
  }

  @Nested
  final class Fuzzy {
    @Test
    void should_ReturnProjectionsInRelevanceOrder_When_ListingsMatch() {
      // given
      var command = new SearchListings.Command("mountan bike", 20, SearchListings.Type.FUZZY);
      var listings =
          List.of(
              new ListingSearchProjection(
                  UUID.fromString("00000000-0000-0000-0000-000000000002"),
                  "Mountain bike",
                  "Used once",
                  12345,
                  Currency.getInstance("EUR"),
                  ListingStatus.AVAILABLE),
              new ListingSearchProjection(
                  UUID.fromString("00000000-0000-0000-0000-000000000001"),
                  "Bicycle",
                  "Suitable for mountain bike trails",
                  6500,
                  Currency.getInstance("EUR"),
                  ListingStatus.AVAILABLE));
      when(listingSearchRepository.fuzzySearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(listings, false));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(listings);
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).fuzzySearch("mountan bike", 20);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }

    @Test
    void should_ReturnEmptyResults_When_NoListingsMatch() {
      // given
      var command = new SearchListings.Command("unmatched query", 20, SearchListings.Type.FUZZY);
      when(listingSearchRepository.fuzzySearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(List.of(), false));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(List.of());
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).fuzzySearch("unmatched query", 20);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void should_LogWarningAndReturnMatches_When_ResultsArePartial(boolean empty) {
      // given
      var command = new SearchListings.Command("bike", 20, SearchListings.Type.FUZZY);
      var listings =
          empty
              ? List.<ListingSearchProjection>of()
              : List.of(ListingSearchProjection.from(listing(randomUUID())));
      when(listingSearchRepository.fuzzySearch(anyString(), anyInt()))
          .thenReturn(new ListingSearchResult(listings, true));

      // when
      var actual = underTest.execute(command);

      // then
      var expected = new SearchListings.Result(listings);
      assertThat(actual).isEqualTo(expected);
      verify(listingSearchRepository).fuzzySearch("bike", 20);
      assertThat(logs.list).hasSize(1);
      assertThat(logs.list.getFirst().getLevel()).isEqualTo(Level.WARN);
      assertThat(logs.list.getFirst().getFormattedMessage())
          .isEqualTo("Incomplete listing search: type=FUZZY, returnedListings=" + listings.size());
    }

    @Test
    void should_PropagateFailure_When_SearchFails() {
      // given
      var command = new SearchListings.Command("mountan bike", 20, SearchListings.Type.FUZZY);
      var failure = new IllegalStateException("Search unavailable");
      when(listingSearchRepository.fuzzySearch(anyString(), anyInt())).thenThrow(failure);

      // when
      var actual = catchThrowable(() -> underTest.execute(command));

      // then
      assertThat(actual).isSameAs(failure);
      verify(listingSearchRepository).fuzzySearch("mountan bike", 20);
      verifyNoMoreInteractions(listingSearchRepository);
      assertThat(logs.list).isEmpty();
    }
  }
}
