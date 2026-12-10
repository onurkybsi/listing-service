package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listings.LISTINGS;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithDebezium;
import com.onurkayabasi.listingservice.support.WithElasticsearch;
import java.net.URI;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@WithDebezium
@WithElasticsearch
@SpringBootTest(classes = ListingServiceApplication.class, webEnvironment = RANDOM_PORT)
@Tag("e2e")
final class ListingWriteAndSyncTest {
  @Autowired private JsonMapper jsonMapper;

  @Value("${local.server.port}")
  private int port;

  @Autowired private PostgresqlTestSupport postgres;
  private RestClient restClient;

  @BeforeEach
  void setUp() {
    restClient = RestClient.create("http://localhost:" + port);
  }

  @Test
  void should_CreateListingAndSynchronizeSearch() {
    // given
    var sellerId = randomUUID();

    // when
    var actual = createListing(sellerId);

    // then
    var expected = verifyCreatedListing(actual, sellerId);
    verifyListingPersisted(expected);
    verifyOutboxPersisted(expected);
    verifyReadListing(expected);
    verifySearchSynchronized(expected);
  }

  @Test
  void should_UpdateListingAndSynchronizeSearch() {
    // given
    var sellerId = randomUUID();
    var original = verifyCreatedListing(createListing(sellerId), sellerId);
    verifySearchSynchronized(original);

    // when
    var actual = updateListing(original.id(), sellerId);

    // then
    var expected = verifyUpdatedListing(actual, original);
    verifyListingPersisted(expected);
    verifyOutboxPersisted(original);
    verifyOutboxPersisted(expected);
    verifyReadListing(expected);
    verifySearchSynchronized(expected);
  }

  private ResponseEntity<Listing> createListing(UUID sellerId) {
    return restClient
        .post()
        .uri("/listings")
        .header("X-User-Id", sellerId.toString())
        .contentType(APPLICATION_JSON)
        .body(
            """
            {
              "title": "Mountain bicycle",
              "description": "Used once",
              "price": 12345,
              "currency": "EUR"
            }
            """)
        .retrieve()
        .toEntity(Listing.class);
  }

  private ResponseEntity<Listing> updateListing(UUID id, UUID sellerId) {
    return restClient
        .put()
        .uri("/listings/{id}", id)
        .header("X-User-Id", sellerId.toString())
        .contentType(APPLICATION_JSON)
        .body(
            """
            {
              "title": "Mountain touring bicycle",
              "description": "Serviced and ready to ride",
              "price": 23456,
              "currency": "USD"
            }
            """)
        .retrieve()
        .toEntity(Listing.class);
  }

  private void verifyListingPersisted(Listing expected) {
    var actual =
        postgres
            .dslContext()
            .selectFrom(LISTINGS)
            .where(LISTINGS.ID.eq(expected.id()))
            .fetchSingle();
    assertThat(actual.getId()).isEqualTo(expected.id());
    assertThat(actual.getCreatedAt()).isEqualTo(expected.createdAt());
    assertThat(actual.getUpdatedAt()).isEqualTo(expected.updatedAt());
    assertThat(actual.getSellerId()).isEqualTo(expected.sellerId());
    assertThat(actual.getTitle()).isEqualTo(expected.title());
    assertThat(actual.getDescription()).isEqualTo(expected.description());
    assertThat(actual.getPrice()).isEqualTo(expected.price());
    assertThat(actual.getCurrency()).isEqualTo(expected.currency().getCurrencyCode());
    assertThat(actual.getStatus().getLiteral()).isEqualTo(expected.status().name());
    assertThat(actual.getVersion()).isEqualTo(expected.version());
  }

  private void verifyOutboxPersisted(Listing expected) {
    var actual =
        postgres
            .dslContext()
            .selectFrom(OUTBOX)
            .where(OUTBOX.AGGREGATE_ID.eq(expected.id()))
            .and("payload -> 'payload' ->> 'version' = ?", Long.toString(expected.version()))
            .fetchSingle();
    assertThat(actual.getId()).isNotNull();
    assertThat(actual.getCreatedAt()).isEqualTo(expected.updatedAt());
    assertThat(actual.getAggregateId()).isEqualTo(expected.id());
    assertThat(actual.getAggregateType()).isEqualTo(Listing.class.getSimpleName());
    assertThat(actual.getEventType()).isEqualTo("listing-changed.v1");
    var expectedEvent = ListingChangedEvent.from(actual.getId(), expected);
    assertThat(jsonMapper.readValue(actual.getPayload().data(), ListingChangedEvent.class))
        .isEqualTo(expectedEvent);
  }

  private void verifyReadListing(Listing expected) {
    assertThat(restClient.get().uri("/listings/{id}", expected.id()).retrieve().body(Listing.class))
        .isEqualTo(expected);
  }

  private void verifySearchSynchronized(Listing expected) {
    var expectedProjection = ListingSearchProjection.from(expected);
    await()
        .atMost(ofSeconds(60))
        .pollInterval(ofMillis(200))
        .untilAsserted(() -> {
          var indexed =
              restClient
                  .get()
                  .uri("/listings/search?query=mountain&limit=10")
                  .retrieve()
                  .toEntity(ListingSearchProjection[].class);
          assertThat(indexed.getStatusCode()).isEqualTo(OK);
          assertThat(indexed.getBody()).contains(expectedProjection);
        });
  }

  private static Listing verifyCreatedListing(ResponseEntity<Listing> actual, UUID sellerId) {
    assertThat(actual.getStatusCode()).isEqualTo(CREATED);
    var created = actual.getBody();
    var expected =
        new Listing(
            created.id(),
            NOW,
            NOW,
            sellerId,
            "Mountain bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.AVAILABLE,
            1);
    assertThat(created).isEqualTo(expected);
    assertThat(actual.getHeaders().getLocation())
        .isEqualTo(URI.create("/listings/" + expected.id()));
    return expected;
  }

  private static Listing verifyUpdatedListing(ResponseEntity<Listing> actual, Listing original) {
    assertThat(actual.getStatusCode()).isEqualTo(OK);
    var expected =
        new Listing(
            original.id(),
            original.createdAt(),
            NOW,
            original.sellerId(),
            "Mountain touring bicycle",
            "Serviced and ready to ride",
            23456,
            Currency.getInstance("USD"),
            ListingStatus.AVAILABLE,
            2);
    assertThat(actual.getBody()).isEqualTo(expected);
    return expected;
  }
}
