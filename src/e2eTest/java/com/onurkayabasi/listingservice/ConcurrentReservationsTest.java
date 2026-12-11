package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.support.AdjustableClock;
import com.onurkayabasi.listingservice.support.ElasticsearchTestSupport;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithDebezium;
import com.onurkayabasi.listingservice.support.WithElasticsearch;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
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
@SpringBootTest(
    classes = ListingServiceApplication.class,
    webEnvironment = RANDOM_PORT,
    properties = {"scheduling.reservation-expiration.enabled=false", "test.clock.adjustable=true"})
@Tag("e2e")
final class ConcurrentReservationsTest {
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
  void should_ReserveForOnlyOneBuyer_When_DifferentBuyersCompete() throws Exception {
    // given
    var listing = createListing();
    search.verifyAvailable(listing, listing.title());

    // when
    var actual = compete(listing.id());

    // then
    var expectedReservation = verifyResponses(actual, listing.id());
    verifyReservationsPersisted(expectedReservation);
    var expectedListing = listing.reserve(NOW);
    assertThat(listingApi.read(expectedListing.id())).isEqualTo(expectedListing);
    outbox.verifyHistory(listing.id(), listing, expectedListing);
    search.verifyReserved(expectedListing, expectedListing.title());
  }

  @Test
  void should_ReturnExistingReservation_When_BuyerRetries() {
    // given
    var listing = createListing();
    var originalResponse = listingApi.reserve(listing.id(), randomUUID());
    assertThat(originalResponse.getStatusCode()).isEqualTo(CREATED);
    var originalBody = jsonMapper.readValue(originalResponse.getBody(), Reservation.class);
    clock.setInstant(NOW.plusMinutes(5).toInstant());

    // when
    var actual = listingApi.reserve(listing.id(), originalBody.buyerId());

    // then
    assertThat(actual.getStatusCode()).isEqualTo(CREATED);
    assertThat(actual.getHeaders().getLocation())
        .isEqualTo(originalResponse.getHeaders().getLocation());
    assertThat(jsonMapper.readValue(actual.getBody(), Reservation.class)).isEqualTo(originalBody);
    verifyReservationsPersisted(originalBody);
    var expectedListing = listing.reserve(NOW);
    assertThat(listingApi.read(expectedListing.id())).isEqualTo(expectedListing);
    outbox.verifyHistory(listing.id(), listing, expectedListing);
    search.verifyReserved(expectedListing, expectedListing.title());
  }

  @Test
  void should_ReplaceExpiredReservationForOnlyOneBuyer_When_BuyersCompeteBeforeScheduledCleanup()
      throws Exception {
    // given
    var listing = createListing();
    search.verifyAvailable(listing, listing.title());
    var originalResponse = listingApi.reserve(listing.id(), randomUUID());
    assertThat(originalResponse.getStatusCode()).isEqualTo(CREATED);
    var originalBody = jsonMapper.readValue(originalResponse.getBody(), Reservation.class);
    var firstReserved = listing.reserve(NOW);
    search.verifyReserved(firstReserved, firstReserved.title());
    clock.setInstant(originalBody.expiresAt().toInstant()); // Reservation expired.

    // when
    var actual = compete(listing.id());

    // then
    var expectedReservation = verifyResponses(actual, listing.id());
    assertThat(expectedReservation.id())
        .isNotEqualTo(originalBody.id()); // As new reservation created.
    verifyReservationsPersisted(originalBody.expire(originalBody.expiresAt()), expectedReservation);
    var released = firstReserved.release(originalBody.expiresAt());
    var secondReserved = released.reserve(originalBody.expiresAt());
    assertThat(listingApi.read(secondReserved.id())).isEqualTo(secondReserved);
    outbox.verifyHistory(listing.id(), listing, firstReserved, released, secondReserved);
    search.verifyReserved(secondReserved, secondReserved.title());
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

  private List<ResponseEntity<String>> compete(UUID listingId) throws Exception {
    try (var executor = newVirtualThreadPerTaskExecutor()) {
      var requests = new ArrayList<Callable<ResponseEntity<String>>>();
      for (var i = 0; i < 10; i++) {
        requests.add(() -> listingApi.reserve(listingId, randomUUID()));
      }
      var responses = new ArrayList<ResponseEntity<String>>();
      for (var response : executor.invokeAll(requests, 30, SECONDS)) {
        responses.add(response.get());
      }
      return responses;
    }
  }

  private Reservation verifyResponses(List<ResponseEntity<String>> responses, UUID listingId) {
    assertThat(responses)
        .extracting(response -> response.getStatusCode().value())
        .hasSize(10)
        .containsOnlyOnce(201)
        .containsOnly(201, 409);
    // Verify the success:
    var created =
        responses.stream()
            .filter(response -> response.getStatusCode().equals(CREATED))
            .findFirst()
            .orElseThrow();
    var createdBody = jsonMapper.readValue(created.getBody(), Reservation.class);
    var now = OffsetDateTime.now(clock);
    var expected =
        new Reservation(
            createdBody.id(),
            now,
            now,
            listingId,
            createdBody.buyerId(),
            now,
            now.plusMinutes(15),
            ReservationStatus.ACTIVE);
    assertThat(createdBody).isEqualTo(expected);
    assertThat(created.getHeaders().getLocation())
        .isEqualTo(URI.create("/listings/" + listingId + "/reservations/" + createdBody.id()));
    // Verify the conflicts:
    assertThat(responses)
        .filteredOn(response -> response.getStatusCode().equals(CONFLICT))
        .hasSize(9)
        .allSatisfy(response -> {
          assertThat(response.getHeaders().getContentType()).isEqualTo(APPLICATION_PROBLEM_JSON);
          var body = jsonMapper.readTree(response.getBody());
          assertThat(body.path("status").asInt()).isEqualTo(409);
          assertThat(body.path("title").asString()).isEqualTo("Conflict");
          assertThat(body.path("detail").asString())
              .isIn("Listing is not available: " + listingId, "Listing has changed: " + listingId);
        });
    return expected;
  }

  private void verifyReservationsPersisted(Reservation... expected) {
    var actual =
        postgres
            .dslContext()
            .selectFrom(RESERVATIONS)
            .where(RESERVATIONS.LISTING_ID.eq(expected[0].listingId()))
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
    assertThat(actual).containsExactlyInAnyOrder(expected);
  }
}
