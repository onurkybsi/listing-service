package com.onurkayabasi.listingservice.adapter.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import co.elastic.clients.elasticsearch.core.IndexRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.dto.ListingSearchResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.io.IOException;
import org.springframework.stereotype.Component;

@Component
final class ListingSearchRepositoryElasticsearchImpl implements ListingSearchRepository {
  private static final String INDEX = "listings-v1";

  private final ElasticsearchClient client;

  ListingSearchRepositoryElasticsearchImpl(ElasticsearchClient client) {
    this.client = client;
  }

  @Override
  public IndexingResult apply(ListingSearchProjection listing, long version) {
    return execute(() -> {
      try {
        client.index(
            IndexRequest.of(request ->
                request
                    .index(INDEX)
                    .id(listing.id().toString())
                    .version(version)
                    .versionType(VersionType.External)
                    .document(ListingDocument.from(listing, version))));
        return new IndexingResult.Applied();
      } catch (ElasticsearchException ex) {
        if (isConflictError(ex)) {
          return new IndexingResult.DuplicateOrOlder();
        }
        throw ex;
      }
    });
  }

  @Override
  public ListingSearchResult autocompleteSearch(String query, int limit) {
    return search(
        Query.of(q ->
            q.multiMatch(match ->
                match
                    .query(query)
                    .type(TextQueryType.BoolPrefix)
                    .fields(
                        "title.autocomplete",
                        "title.autocomplete._2gram",
                        "title.autocomplete._3gram"))),
        limit);
  }

  @Override
  public ListingSearchResult fuzzySearch(String query, int limit) {
    return search(
        Query.of(q ->
            q.multiMatch(match ->
                match
                    .query(query)
                    .fields("title^3", "description")
                    .fuzziness("AUTO:3,6")
                    .prefixLength(1)
                    .maxExpansions(25))),
        limit);
  }

  private ListingSearchResult search(Query query, int limit) {
    return execute(() -> {
      var response =
          client.search(
              request ->
                  request
                      .index(INDEX)
                      .size(limit)
                      .timeout("1s")
                      .trackTotalHits(total -> total.enabled(false))
                      .query(q ->
                          q.bool(bool ->
                              bool.must(query)
                                  .filter(filter ->
                                      filter.term(
                                          term -> term.field("status").value("AVAILABLE"))))),
              ListingDocument.class);
      return toResult(response);
    });
  }

  private static <T> T execute(Operation<T> operation) {
    try {
      return operation.execute();
    } catch (ElasticsearchException ex) {
      throw toApplicationException(ex);
    } catch (IOException ex) {
      throw new RetryableException("Elasticsearch request failed with IOException!", ex);
    }
  }

  private static RuntimeException toApplicationException(ElasticsearchException from) {
    if (from.status() == 408 || from.status() == 429 || from.status() >= 500) {
      return new RetryableException("Elasticsearch temporarily unavailable!", from);
    }
    return new PermanentException("Elasticsearch rejected the request!", from);
  }

  private static boolean isConflictError(ElasticsearchException ex) {
    return ex.status() == 409 && "version_conflict_engine_exception".equals(ex.error().type());
  }

  @SuppressWarnings("null")
  private static ListingSearchResult toResult(SearchResponse<ListingDocument> from) {
    return new ListingSearchResult(
        from.hits().hits().stream().map(hit -> hit.source().toProjection()).toList(),
        isIncomplete(from));
  }

  private static boolean isIncomplete(SearchResponse<?> response) {
    return response.timedOut() || response.shards().failed().intValue() != 0;
  }

  @FunctionalInterface
  private interface Operation<T> {
    T execute() throws IOException;
  }
}
