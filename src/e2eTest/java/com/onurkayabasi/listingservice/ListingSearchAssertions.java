package com.onurkayabasi.listingservice;

import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.HttpStatus.OK;

import co.elastic.clients.json.JsonData;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.support.ElasticsearchTestSupport;
import org.awaitility.core.ConditionFactory;

record ListingSearchAssertions(ElasticsearchTestSupport elasticsearch, ListingApi listingApi) {
  void verifyAvailable(Listing resource, String query) {
    var expectedProjection = ListingSearchProjection.from(resource);
    awaitSearch()
        .untilAsserted(() -> {
          assertThat(search("search", query)).contains(expectedProjection);
          assertThat(search("autocomplete", query)).contains(expectedProjection);
        });
  }

  @SuppressWarnings("null")
  void verifyReserved(Listing reserved, String query) {
    awaitSearch()
        .untilAsserted(() -> {
          // Absence alone could pass before the reservation event has reached Elasticsearch.
          var indexed =
              elasticsearch
                  .client()
                  .get(
                      request -> request.index("listings-v1").id(reserved.id().toString()),
                      JsonData.class);
          assertThat(indexed.found()).isTrue();
          var source = indexed.source().toJson().asJsonObject();
          assertThat(source.getString("status")).isEqualTo(ListingStatus.RESERVED.name());
          assertThat(source.getJsonNumber("version").longValue()).isEqualTo(reserved.version());
          assertThat(search("autocomplete", query))
              .extracting(ListingSearchProjection::id)
              .doesNotContain(reserved.id());
        });
  }

  private ListingSearchProjection[] search(String endpoint, String query) {
    var actual = listingApi.search(endpoint, query);
    assertThat(actual.getStatusCode()).isEqualTo(OK);
    return actual.getBody();
  }

  private static ConditionFactory awaitSearch() {
    return await().atMost(ofSeconds(60)).pollInterval(ofMillis(200));
  }
}
