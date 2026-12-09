package com.onurkayabasi.listingservice.adapter.search;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.transport.rest5_client.Rest5ClientTransport;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

@Tag("elasticsearch")
final class ListingSearchRepositoryElasticsearchImplIntegrationTest {
  // Closed by stop() in @AfterAll.
  @SuppressWarnings("resource")
  private static final GenericContainer<?> ELASTICSEARCH =
      new GenericContainer<>("docker.elastic.co/elasticsearch/elasticsearch:9.6.0")
          .withEnv("discovery.type", "single-node")
          .withEnv("xpack.security.enabled", "false")
          .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
          .withExposedPorts(9200)
          .waitingFor(Wait.forHttp("/"));

  private static ElasticsearchClient client;
  private static Rest5ClientTransport transport;

  private ListingSearchRepositoryElasticsearchImpl underTest;

  @BeforeAll
  static void start() throws Exception {
    ELASTICSEARCH.start();
    transport =
        ElasticsearchConfiguration.elasticsearchTransport(
            "http://" + ELASTICSEARCH.getHost() + ":" + ELASTICSEARCH.getMappedPort(9200));
    client = ElasticsearchConfiguration.elasticsearchClient(transport);
  }

  @AfterAll
  static void stop() throws Exception {
    if (transport != null) {
      transport.close();
    }
    ELASTICSEARCH.stop();
  }

  @BeforeEach
  void setUp() throws Exception {
    if (client.indices().exists(request -> request.index("listings-v1")).value()) {
      client.indices().delete(request -> request.index("listings-v1"));
    }
    var mapping = Files.readString(Path.of("infrastructure/elasticsearch/listings.json"));
    client
        .indices()
        .create(request -> request.index("listings-v1").withJson(new StringReader(mapping)));
    underTest = new ListingSearchRepositoryElasticsearchImpl(client);
  }

  @Nested
  class Apply {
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
      refreshIndex();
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
      refreshIndex();
      assertThat(underTest.autocompleteSearch("bike", 10).listings()).isEmpty();
      assertThat(underTest.fuzzySearch("bike", 20).listings()).isEmpty();
      assertThat(underTest.apply(original, 3)).isEqualTo(new IndexingResult.Applied());
      refreshIndex();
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
  class AutocompleteSearch {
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
      refreshIndex();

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
  class FuzzySearch {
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
      refreshIndex();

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
      refreshIndex();

      // when
      var actual = underTest.fuzzySearch("mountan", 20);

      // then
      assertThat(actual.incomplete()).isFalse();
      assertThat(actual.listings()).containsExactly(descriptionMatch);
    }
  }

  // A refresh makes recent operations performed on one or more indices available for search.
  private static void refreshIndex() throws Exception {
    client.indices().refresh(request -> request.index("listings-v1"));
  }

  private static ListingSearchProjection projection(
      ListingSearchProjection source, String title, ListingStatus status) {
    return new ListingSearchProjection(
        source.id(), title, source.description(), source.price(), source.currency(), status);
  }
}
