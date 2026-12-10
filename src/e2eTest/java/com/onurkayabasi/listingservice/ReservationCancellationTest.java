package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.support.AdjustableClock;
import com.onurkayabasi.listingservice.support.ElasticsearchTestSupport;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithDebezium;
import com.onurkayabasi.listingservice.support.WithElasticsearch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@WithDebezium
@WithElasticsearch
@SpringBootTest(
    classes = ListingServiceApplication.class,
    webEnvironment = RANDOM_PORT,
    properties = {"scheduling.reservation-expiration.enabled=false", "test.clock.adjustable=true"})
@Tag("e2e")
final class ReservationCancellationTest {
  @Autowired private AdjustableClock clock;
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
    clock.setInstant(NOW.toInstant());
    listingApi = new ListingApi(port);
    outbox = new ListingOutboxAssertions(jsonMapper, postgres);
    search = new ListingSearchAssertions(elasticsearch, listingApi);
  }

  @Test
  void should_CancelReservationAndReleaseListing_When_BuyerCancelsBeforeExpiry() {
    // given
    var listing = createListing();
    var reservation = reserve(listing);
    var reserved = listing.reserve(NOW);
    search.verifyReserved(reserved, reserved.title());
    var now = NOW.plusMinutes(5);
    clock.setInstant(now.toInstant());

    // when
    var actual = listingApi.cancel(listing.id(), reservation.id(), reservation.buyerId());

    // then
    var expected = reservation.cancel(now);
    assertThat(actual.getStatusCode()).isEqualTo(OK);
    assertThat(jsonMapper.readValue(actual.getBody(), Reservation.class)).isEqualTo(expected);
    verifyReservationPersisted(expected);
    var expectedListing = reserved.release(now);
    assertThat(listingApi.read(listing.id())).isEqualTo(expectedListing);
    outbox.verifyHistory(listing.id(), listing, reserved, expectedListing);
    search.verifyAvailable(expectedListing, expectedListing.title());
  }

  @Test
  void should_ExpireReservationAndReleaseListing_When_BuyerCancelsAtExpiryBeforeScheduledCleanup() {
    // given
    var listing = createListing();
    var reservation = reserve(listing);
    var reserved = listing.reserve(NOW);
    search.verifyReserved(reserved, reserved.title());
    clock.setInstant(reservation.expiresAt().toInstant());

    // when
    var actual = listingApi.cancel(listing.id(), reservation.id(), reservation.buyerId());

    // then
    var expected = reservation.expire(reservation.expiresAt());
    assertThat(actual.getStatusCode()).isEqualTo(CONFLICT);
    assertThat(actual.getHeaders().getContentType()).isEqualTo(APPLICATION_PROBLEM_JSON);
    var body = jsonMapper.readTree(actual.getBody());
    assertThat(body.path("status").asInt()).isEqualTo(409);
    assertThat(body.path("title").asString()).isEqualTo("Conflict");
    assertThat(body.path("detail").asString())
        .isEqualTo("Reservation has expired: " + reservation.id());
    verifyReservationPersisted(expected);
    var expectedListing = reserved.release(reservation.expiresAt());
    assertThat(listingApi.read(listing.id())).isEqualTo(expectedListing);
    outbox.verifyHistory(listing.id(), listing, reserved, expectedListing);
    search.verifyAvailable(expectedListing, expectedListing.title());
  }

  private Listing createListing() {
    var actual =
        listingApi.create(
            randomUUID(),
            new ListingApi.ListingRequest(
                "Bicycle" + randomUUID().toString().replace("-", ""), "Used once", 12345, "EUR"));
    assertThat(actual.getStatusCode()).isEqualTo(CREATED);
    assertThat(actual.getBody()).isNotNull();
    return actual.getBody();
  }

  private Reservation reserve(Listing listing) {
    var actual = listingApi.reserve(listing.id(), randomUUID());
    assertThat(actual.getStatusCode()).isEqualTo(CREATED);
    return jsonMapper.readValue(actual.getBody(), Reservation.class);
  }

  private void verifyReservationPersisted(Reservation expected) {
    var actual =
        postgres
            .dslContext()
            .selectFrom(RESERVATIONS)
            .where(RESERVATIONS.LISTING_ID.eq(expected.listingId()))
            .fetch(record ->
                new Reservation(
                    record.getId(),
                    record.getCreatedAt(),
                    record.getUpdatedAt(),
                    record.getListingId(),
                    record.getBuyerId(),
                    record.getReservedAt(),
                    record.getExpiresAt(),
                    ReservationStatus.valueOf(record.getStatus().getLiteral())));
    assertThat(actual).containsExactly(expected);
  }
}
