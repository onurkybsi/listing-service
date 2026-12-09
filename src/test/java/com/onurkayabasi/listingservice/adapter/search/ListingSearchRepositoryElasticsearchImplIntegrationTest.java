package com.onurkayabasi.listingservice.adapter.search;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.support.ElasticsearchTestSupport;
import com.onurkayabasi.listingservice.support.WithElasticsearch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@WithElasticsearch
@Import(ListingSearchRepositoryElasticsearchImpl.class)
final class ListingSearchRepositoryElasticsearchImplIntegrationTest {
  @Autowired private ElasticsearchTestSupport elasticsearch;
  @Autowired private ListingSearchRepositoryElasticsearchImpl underTest;

  @BeforeEach
  void setUp() throws Exception {
    elasticsearch.resetIndex();
  }

  @Nested
  final class Apply {
    @Test
    void should_ApplyNewerVersion() throws Exception {
      // given
      var original = ListingSearchProjection.from(listing(randomUUID()));
      underTest.apply(original, 1);
      var updated = projection(original, "Mountain bicycle", ListingStatus.AVAILABLE);

      // when
      var actual = underTest.apply(updated, 2);

      // then
      assertThat(actual).isEqualTo(new IndexingResult.Applied());
      elasticsearch.refreshIndex();
      assertThat(underTest.autocompleteSearch("mount", 10).listings()).containsExactly(updated);
    }

    @Test
    void should_RetainExistingVersion_When_OldOrDuplicateListingArrive() throws Exception {
      // given
      var original = ListingSearchProjection.from(listing(randomUUID()));
      underTest.apply(projection(original, original.title(), ListingStatus.RESERVED), 2);

      // when
      var old = underTest.apply(original, 1);
      var duplicate = underTest.apply(original, 2);

      // then
      assertThat(old).isEqualTo(new IndexingResult.DuplicateOrOlder());
      assertThat(duplicate).isEqualTo(new IndexingResult.DuplicateOrOlder());
      elasticsearch.refreshIndex();
      assertThat(underTest.autocompleteSearch("bike", 10).listings()).isEmpty();
      assertThat(underTest.fuzzySearch("bike", 20).listings()).isEmpty();
      assertThat(underTest.apply(original, 3)).isEqualTo(new IndexingResult.Applied());
      elasticsearch.refreshIndex();
      assertThat(underTest.autocompleteSearch("bike", 10).listings()).containsExactly(original);
    }

    @Test
    void should_PropagatePermanentFailure_When_ServerRejectsVersion() {
      // given
      var original = ListingSearchProjection.from(listing(randomUUID()));

      // when
      var actual = catchThrowable(() -> underTest.apply(original, -1));

      // then
      assertThat(actual).isInstanceOf(PermanentException.class);
    }
  }

  @Nested
  final class AutocompleteSearch {
    @Test
    void should_ReturnBoundedAvailableTitlePrefixes_When_QueryMatches() throws Exception {
      // given
      var first =
          projection(
              ListingSearchProjection.from(listing(randomUUID())),
              "Mountain bicycle",
              ListingStatus.AVAILABLE);
      var second =
          projection(
              ListingSearchProjection.from(listing(randomUUID())),
              "Mountain boots",
              ListingStatus.AVAILABLE);
      underTest.apply(first, 1);
      underTest.apply(second, 1);
      underTest.apply(projection(first, first.title(), ListingStatus.SOLD), 2);
      elasticsearch.refreshIndex();

      // when
      var actual = underTest.autocompleteSearch("mount", 1);

      // then
      assertThat(actual.incomplete()).isFalse();
      assertThat(actual.listings()).containsExactly(second);
      assertThat(underTest.autocompleteSearch("moutn", 10).listings()).isEmpty();
      assertThat(underTest.autocompleteSearch("used", 10).listings()).isEmpty();
    }
  }

  @Nested
  final class FuzzySearch {
    @Test
    void should_RankTitleMatchFirstWithinLimit() throws Exception {
      // given
      var titleMatch =
          projection(
              ListingSearchProjection.from(listing(randomUUID())),
              "Mountain bicycle",
              ListingStatus.AVAILABLE);
      var descriptionMatch =
          new ListingSearchProjection(
              randomUUID(),
              "Outdoor equipment",
              "Mountain bicycle",
              titleMatch.price(),
              titleMatch.currency(),
              ListingStatus.AVAILABLE);
      underTest.apply(titleMatch, 1);
      underTest.apply(descriptionMatch, 1);
      elasticsearch.refreshIndex();

      // when
      var unlimited = underTest.fuzzySearch("mountan", 20);
      var limited = underTest.fuzzySearch("mountan", 1);

      // then
      assertThat(unlimited.incomplete()).isFalse();
      assertThat(unlimited.listings()).containsExactly(titleMatch, descriptionMatch);
      assertThat(limited.incomplete()).isFalse();
      assertThat(limited.listings()).containsExactly(titleMatch);
    }

    @Test
    void should_ExcludeReservedListing() throws Exception {
      // given
      var titleMatch =
          projection(
              ListingSearchProjection.from(listing(randomUUID())),
              "Mountain bicycle",
              ListingStatus.RESERVED);
      var descriptionMatch =
          new ListingSearchProjection(
              randomUUID(),
              "Outdoor equipment",
              "Mountain bicycle",
              titleMatch.price(),
              titleMatch.currency(),
              ListingStatus.AVAILABLE);
      underTest.apply(titleMatch, 1);
      underTest.apply(descriptionMatch, 1);
      elasticsearch.refreshIndex();

      // when
      var actual = underTest.fuzzySearch("mountan", 20);

      // then
      assertThat(actual.incomplete()).isFalse();
      assertThat(actual.listings()).containsExactly(descriptionMatch);
    }
  }

  private static ListingSearchProjection projection(
      ListingSearchProjection source, String title, ListingStatus status) {
    return new ListingSearchProjection(
        source.id(), title, source.description(), source.price(), source.currency(), status);
  }
}
