package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;

import co.elastic.clients.json.JsonData;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@WithDebezium
@WithElasticsearch
@SpringBootTest(
    classes = ListingServiceApplication.class,
    webEnvironment = RANDOM_PORT,
    properties = {"scheduling.reservation-expiration.enabled=false", "test.clock.adjustable=true"})
@Tag("e2e")
@SuppressWarnings("null")
final class ConcurrentReservationsTest {
  @Autowired private AdjustableClock clock;
  @Autowired private ElasticsearchTestSupport elasticsearch;
  @Autowired private JsonMapper jsonMapper;

  @Value("${local.server.port}")
  private int port;

  @Autowired private PostgresqlTestSupport postgres;
  private RestClient restClient;

  @BeforeEach
  void setUp() {
    clock.setInstant(NOW.toInstant());
    var requestFactory = new JdkClientHttpRequestFactory();
    requestFactory.setReadTimeout(ofSeconds(30));
    restClient =
        RestClient.builder()
            .baseUrl("http://localhost:" + port)
            .requestFactory(requestFactory)
            .build();
  }

  @Test
  void should_ReserveForOnlyOneBuyer_When_DifferentBuyersCompete() throws Exception {
    // given
    var listing = createListing();
    verifySearchAvailable(listing);

    // when
    var actual = compete(listing.id());

    // then
    var expectedReservation = verifyResponses(actual, listing.id());
    verifyReservationsPersisted(expectedReservation);
    var expectedListing = listing.reserve(NOW);
    verifyListingAndOutboxEntries(expectedListing, listing, expectedListing);
    verifySearchReserved(expectedListing);
  }

  @Test
  void should_ReturnExistingReservation_When_BuyerRetries() {
    // given
    var listing = createListing();
    var originalResponse = reserve(listing.id(), randomUUID());
    assertThat(originalResponse.getStatusCode()).isEqualTo(CREATED);
    var originalBody = jsonMapper.readValue(originalResponse.getBody(), Reservation.class);
    clock.setInstant(NOW.plusMinutes(5).toInstant());

    // when
    var actual = reserve(listing.id(), originalBody.buyerId());

    // then
    assertThat(actual.getStatusCode()).isEqualTo(CREATED);
    assertThat(actual.getHeaders().getLocation())
        .isEqualTo(originalResponse.getHeaders().getLocation());
    assertThat(jsonMapper.readValue(actual.getBody(), Reservation.class)).isEqualTo(originalBody);
    verifyReservationsPersisted(originalBody);
    var expectedListing = listing.reserve(NOW);
    verifyListingAndOutboxEntries(expectedListing, listing, expectedListing);
    verifySearchReserved(expectedListing);
  }

  @Test
  void should_ReplaceExpiredReservationForOnlyOneBuyer_When_BuyersCompeteBeforeScheduledCleanup()
      throws Exception {
    // given
    var listing = createListing();
    verifySearchAvailable(listing);
    var originalResponse = reserve(listing.id(), randomUUID());
    assertThat(originalResponse.getStatusCode()).isEqualTo(CREATED);
    var originalBody = jsonMapper.readValue(originalResponse.getBody(), Reservation.class);
    var firstReserved = listing.reserve(NOW);
    verifySearchReserved(firstReserved);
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
    verifyListingAndOutboxEntries(secondReserved, listing, firstReserved, released, secondReserved);
    verifySearchReserved(secondReserved);
  }

  private Listing createListing() {
    var actual =
        restClient
            .post()
            .uri("/listings")
            .header("X-User-Id", randomUUID().toString())
            .contentType(APPLICATION_JSON)
            .body(
                Map.of(
                    "title",
                    "Bicycle" + randomUUID().toString().replace("-", ""),
                    "description",
                    "Used once",
                    "price",
                    12345,
                    "currency",
                    "EUR"))
            .retrieve()
            .toEntity(Listing.class);
    assert actual.getStatusCode() == CREATED;
    assert actual.getBody() != null;
    return actual.getBody();
  }

  private void verifySearchAvailable(Listing listing) {
    await()
        .atMost(ofSeconds(60))
        .pollInterval(ofMillis(200))
        .untilAsserted(() -> {
          var expected = ListingSearchProjection.from(listing);
          assertThat(search("search", listing.title())).contains(expected);
          assertThat(search("autocomplete", listing.title())).contains(expected);
        });
  }

  private ListingSearchProjection[] search(String endpoint, String query) {
    return restClient
        .get()
        .uri("/listings/{endpoint}?query={query}&limit=10", endpoint, query)
        .retrieve()
        .body(ListingSearchProjection[].class);
  }

  private List<ResponseEntity<String>> compete(UUID listingId) throws Exception {
    try (var executor = newVirtualThreadPerTaskExecutor()) {
      var requests = new ArrayList<Callable<ResponseEntity<String>>>();
      for (var i = 0; i < 10; i++) {
        requests.add(() -> reserve(listingId, randomUUID()));
      }
      var responses = new ArrayList<ResponseEntity<String>>();
      for (var response : executor.invokeAll(requests, 30, SECONDS)) {
        responses.add(response.get());
      }
      return responses;
    }
  }

  private ResponseEntity<String> reserve(UUID listingId, UUID buyerId) {
    return restClient
        .post()
        .uri("/listings/{id}/reservations", listingId)
        .header("X-User-Id", buyerId.toString())
        .retrieve()
        .onStatus(status -> status.value() == 409, (request, httpResponse) -> {})
        .toEntity(String.class);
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
              .isEqualTo("Listing is not available: " + listingId);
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

  private void verifyListingAndOutboxEntries(
      Listing expected, Listing... expectedOutboxPayloadResources) {
    // Verify listing:
    var actualListing =
        restClient.get().uri("/listings/{id}", expected.id()).retrieve().body(Listing.class);
    assertThat(actualListing).isEqualTo(expected);
    // Verify outbox:
    var entries =
        postgres
            .dslContext()
            .selectFrom(OUTBOX)
            .where(OUTBOX.AGGREGATE_ID.eq(expected.id()))
            .fetch();
    assertThat(entries).hasSize(expectedOutboxPayloadResources.length);
    // Verify outbox values other than the payload:
    assertThat(entries)
        .allSatisfy(event -> {
          var payload = jsonMapper.readValue(event.getPayload().data(), ListingChangedEvent.class);
          assertThat(payload.id()).isEqualTo(event.getId());
          assertThat(payload.occurredAt()).isEqualTo(event.getCreatedAt());
          assertThat(event.getAggregateType()).isEqualTo("Listing");
          assertThat(event.getEventType()).isEqualTo("listing-changed.v1");
        });
    // Verify outbox payloads:
    assertThat(
            entries.map(event ->
                jsonMapper.readValue(event.getPayload().data(), ListingChangedEvent.class)))
        .extracting(ListingChangedEvent::payload)
        .containsExactlyInAnyOrderElementsOf(
            List.of(expectedOutboxPayloadResources).stream()
                .map(r -> ListingChangedEvent.from(randomUUID(), r).payload())
                .toList());
  }

  private void verifySearchReserved(Listing expected) {
    await()
        .atMost(ofSeconds(60))
        .pollInterval(ofMillis(200))
        .untilAsserted(() -> {
          // Absence alone could pass before the reservation event has reached Elasticsearch.
          var indexed =
              elasticsearch
                  .client()
                  .get(
                      request -> request.index("listings-v1").id(expected.id().toString()),
                      JsonData.class);
          assertThat(indexed.found()).isTrue();
          var source = indexed.source().toJson().asJsonObject();
          assertThat(source.getString("status")).isEqualTo(ListingStatus.RESERVED.name());
          assertThat(source.getJsonNumber("version").longValue()).isEqualTo(expected.version());
          assertThat(search("search", expected.title()))
              .extracting(ListingSearchProjection::id)
              .doesNotContain(expected.id()); // As it is not AVALIABLE anymore
          assertThat(search("autocomplete", expected.title()))
              .extracting(ListingSearchProjection::id)
              .doesNotContain(expected.id()); // As it is not AVALIABLE anymore
        });
  }
}
