package com.onurkayabasi.listingservice.adapter.search;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.ErrorResponse;
import co.elastic.clients.elasticsearch.core.IndexRequest;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.util.ObjectBuilder;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.ListingSearchResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import java.io.IOException;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ListingSearchRepositoryElasticsearchImplTest {
  @Mock private ElasticsearchClient client;
  @InjectMocks private ListingSearchRepositoryElasticsearchImpl underTest;

  @Nested
  class Apply {
    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 502, 503, 504})
    void should_PropagateRetryableFailure_When_ServerTemporarilyFails(int status) throws Exception {
      // given
      var projection = ListingSearchProjection.from(listing(randomUUID()));
      when(client.index(org.mockito.ArgumentMatchers.<IndexRequest<Object>>any()))
          .thenThrow(failure(status, "unavailable"));

      // when
      var actual = catchThrowable(() -> underTest.apply(projection, 1));

      // then
      assertThat(actual).isInstanceOf(RetryableException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 409})
    void should_PropagatePermanentFailure_When_RejectionIsNotVersionConflict(int status)
        throws Exception {
      // given
      var projection = ListingSearchProjection.from(listing(randomUUID()));
      when(client.index(org.mockito.ArgumentMatchers.<IndexRequest<Object>>any()))
          .thenThrow(failure(status, "rejected"));

      // when
      var actual = catchThrowable(() -> underTest.apply(projection, 1));

      // then
      assertThat(actual).isInstanceOf(PermanentException.class);
    }

    @Test
    void should_PropagateRetryableFailure_When_IOExceptionOccurs() throws Exception {
      // given
      var projection = ListingSearchProjection.from(listing(randomUUID()));
      when(client.index(org.mockito.ArgumentMatchers.<IndexRequest<Object>>any()))
          .thenThrow(new IOException("timeout"));

      // when
      var actual = catchThrowable(() -> underTest.apply(projection, 1));

      // then
      assertThat(actual)
          .isInstanceOf(RetryableException.class)
          .hasCauseInstanceOf(IOException.class);
    }
  }

  @Nested
  class AutocompleteSearch {
    @ParameterizedTest
    @CsvSource({
      "false,0,false,false",
      "false,0,false,true",
      "true,0,true,false",
      "false,1,true,false",
      "true,1,true,false",
      "true,0,true,true",
      "false,1,true,true"
    })
    void should_ReturnAvailableMatches_When_SearchCompletesOrReturnsPartialResults(
        boolean timedOut, int failed, boolean incomplete, boolean empty) throws Exception {
      // given
      var projection = ListingSearchProjection.from(listing(randomUUID()));
      var documents =
          empty
              ? List.<Hit<ListingDocument>>of()
              : List.of(
                  Hit.<ListingDocument>of(hit ->
                      hit.index("listings-v1")
                          .id(projection.id().toString())
                          .source(ListingDocument.from(projection, 1))));
      var response =
          SearchResponse.<ListingDocument>of(result ->
              result
                  .took(1)
                  .timedOut(timedOut)
                  .shards(shards -> shards.total(3).successful(3 - failed).failed(failed))
                  .hits(hits -> hits.hits(documents)));
      when(client.search(
              org.mockito.ArgumentMatchers
                  .<Function<SearchRequest.Builder, ObjectBuilder<SearchRequest>>>any(),
              eq(ListingDocument.class)))
          .thenReturn(response);

      // when
      var actual = underTest.autocompleteSearch("bike", 10);

      // then
      var expected = new ListingSearchResult(empty ? List.of() : List.of(projection), incomplete);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_PropagateRetryableFailure_When_TransportFails() throws Exception {
      // given
      when(client.search(
              org.mockito.ArgumentMatchers
                  .<Function<SearchRequest.Builder, ObjectBuilder<SearchRequest>>>any(),
              eq(ListingDocument.class)))
          .thenThrow(new IOException("unavailable"));

      // when
      var actual = catchThrowable(() -> underTest.autocompleteSearch("bike", 10));

      // then
      assertThat(actual)
          .isInstanceOf(RetryableException.class)
          .hasCauseInstanceOf(IOException.class);
    }
  }

  @Nested
  class FuzzySearch {
    @ParameterizedTest
    @CsvSource({
      "false,0,false,false",
      "false,0,false,true",
      "true,0,true,false",
      "false,1,true,false",
      "true,1,true,false",
      "true,0,true,true",
      "false,1,true,true"
    })
    void should_ReturnAvailableMatches_When_SearchCompletesOrReturnsPartialResults(
        boolean timedOut, int failed, boolean incomplete, boolean empty) throws Exception {
      // given
      var projection = ListingSearchProjection.from(listing(randomUUID()));
      var documents =
          empty
              ? List.<Hit<ListingDocument>>of()
              : List.of(
                  Hit.<ListingDocument>of(hit ->
                      hit.index("listings-v1")
                          .id(projection.id().toString())
                          .source(ListingDocument.from(projection, 1))));
      var response =
          SearchResponse.<ListingDocument>of(result ->
              result
                  .took(1)
                  .timedOut(timedOut)
                  .shards(shards -> shards.total(3).successful(3 - failed).failed(failed))
                  .hits(hits -> hits.hits(documents)));
      when(client.search(
              org.mockito.ArgumentMatchers
                  .<Function<SearchRequest.Builder, ObjectBuilder<SearchRequest>>>any(),
              eq(ListingDocument.class)))
          .thenReturn(response);

      // when
      var actual = underTest.fuzzySearch("bike", 20);

      // then
      var expected = new ListingSearchResult(empty ? List.of() : List.of(projection), incomplete);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_PropagateRetryableFailure_When_TransportFails() throws Exception {
      // given
      when(client.search(
              org.mockito.ArgumentMatchers
                  .<Function<SearchRequest.Builder, ObjectBuilder<SearchRequest>>>any(),
              eq(ListingDocument.class)))
          .thenThrow(new IOException("unavailable"));

      // when
      var actual = catchThrowable(() -> underTest.fuzzySearch("bike", 20));

      // then
      assertThat(actual)
          .isInstanceOf(RetryableException.class)
          .hasCauseInstanceOf(IOException.class);
    }
  }

  private static ElasticsearchException failure(int status, String type) {
    return new ElasticsearchException(
        "index",
        ErrorResponse.of(response ->
            response.status(status).error(error -> error.type(type).reason("failure"))));
  }
}
