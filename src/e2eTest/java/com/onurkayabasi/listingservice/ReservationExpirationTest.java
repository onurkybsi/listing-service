package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CREATED;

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
    properties = {
      "scheduling.reservation-expiration.enabled=true",
      "scheduling.reservation-expiration.fixed-delay-ms=200",
      "test.clock.adjustable=true"
    })
@Tag("e2e")
final class ReservationExpirationTest {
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
  void should_ReleaseExpiredListingAndPreserveUnexpiredReservation_When_SchedulerRuns() {
    // given
    var listing = createListing();
    var reservation = reserve(listing);
    var reserved = listing.reserve(NOW);
    clock.setInstant(NOW.plusMinutes(5).toInstant());
    var otherListing = createListing();
    var unexpiredReservation = reserve(otherListing);
    var otherReserved = otherListing.reserve(NOW.plusMinutes(5));
    search.verifyReserved(reserved, reserved.title());
    search.verifyReserved(otherReserved, otherReserved.title());

    // when
    clock.setInstant(reservation.expiresAt().toInstant());

    // then
    // Verify the released reservation:
    var expected = reservation.expire(reservation.expiresAt());
    var expectedListing = reserved.release(reservation.expiresAt());
    await()
        .atMost(ofSeconds(30))
        .pollInterval(ofMillis(200))
        .untilAsserted(() -> {
          verifyReservationPersisted(expected);
          assertThat(listingApi.read(listing.id())).isEqualTo(expectedListing);
          outbox.verifyHistory(listing.id(), listing, reserved, expectedListing);
        });
    search.verifyAvailable(expectedListing, expectedListing.title());
    // Verify the unexpired reservation is still present:
    verifyReservationPersisted(unexpiredReservation);
    assertThat(listingApi.read(otherListing.id())).isEqualTo(otherReserved);
    outbox.verifyHistory(otherListing.id(), otherListing, otherReserved);
    search.verifyReserved(otherReserved, otherReserved.title());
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
