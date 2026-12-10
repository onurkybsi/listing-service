package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listings.LISTINGS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.OK;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.support.ElasticsearchTestSupport;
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
import tools.jackson.databind.json.JsonMapper;

@WithDebezium
@WithElasticsearch
@SpringBootTest(classes = ListingServiceApplication.class, webEnvironment = RANDOM_PORT)
@Tag("e2e")
final class ListingWriteAndSyncTest {
  @Autowired private ElasticsearchTestSupport elasticsearch;
  @Autowired private JsonMapper jsonMapper;
  private ListingApi listingApi;
  private ListingOutboxAssertions outbox;

  @Value("${local.server.port}")
  private int port;

  @Autowired private PostgresqlTestSupport postgres;
  private ListingSearchAssertions search;

  @BeforeEach
  void setUp() {
    listingApi = new ListingApi(port);
    outbox = new ListingOutboxAssertions(jsonMapper, postgres);
    search = new ListingSearchAssertions(elasticsearch, listingApi);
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
    outbox.verifyPayload(expected);
    assertThat(listingApi.read(expected.id())).isEqualTo(expected);
    search.verifyAvailable(expected, "mountain");
  }

  @Test
  void should_UpdateListingAndSynchronizeSearch() {
    // given
    var sellerId = randomUUID();
    var original = verifyCreatedListing(createListing(sellerId), sellerId);
    search.verifyAvailable(original, "mountain");

    // when
    var actual =
        listingApi.update(
            original.id(),
            sellerId,
            new ListingApi.ListingRequest(
                "Mountain touring bicycle", "Serviced and ready to ride", 23456, "USD"));

    // then
    var expected = verifyUpdatedListing(actual, original);
    verifyListingPersisted(expected);
    outbox.verifyPayload(original);
    outbox.verifyPayload(expected);
    assertThat(listingApi.read(expected.id())).isEqualTo(expected);
    search.verifyAvailable(expected, "mountain");
  }

  private ResponseEntity<Listing> createListing(UUID sellerId) {
    return listingApi.create(
        sellerId, new ListingApi.ListingRequest("Mountain bicycle", "Used once", 12345, "EUR"));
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
