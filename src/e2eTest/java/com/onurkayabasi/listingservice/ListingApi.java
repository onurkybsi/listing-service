package com.onurkayabasi.listingservice;

import static java.time.Duration.ofSeconds;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

record ListingApi(RestClient restClient) {
  ListingApi(int port) {
    this(createRestClient(port));
  }

  ResponseEntity<Listing> create(UUID sellerId, ListingRequest request) {
    return restClient
        .post()
        .uri("/listings")
        .header("X-User-Id", sellerId.toString())
        .contentType(APPLICATION_JSON)
        .body(request)
        .retrieve()
        .toEntity(Listing.class);
  }

  Listing read(UUID id) {
    return restClient.get().uri("/listings/{id}", id).retrieve().body(Listing.class);
  }

  ResponseEntity<Listing> update(UUID id, UUID sellerId, ListingRequest request) {
    return restClient
        .put()
        .uri("/listings/{id}", id)
        .header("X-User-Id", sellerId.toString())
        .contentType(APPLICATION_JSON)
        .body(request)
        .retrieve()
        .toEntity(Listing.class);
  }

  ResponseEntity<String> reserve(UUID listingId, UUID buyerId) {
    return restClient
        .post()
        .uri("/listings/{id}/reservations", listingId)
        .header("X-User-Id", buyerId.toString())
        .retrieve()
        .onStatus(status -> status.value() == 409, (request, httpResponse) -> {})
        .toEntity(String.class);
  }

  ResponseEntity<String> cancel(UUID listingId, UUID reservationId, UUID buyerId) {
    return restClient
        .delete()
        .uri("/listings/{id}/reservations/{reservationId}", listingId, reservationId)
        .header("X-User-Id", buyerId.toString())
        .retrieve()
        .onStatus(status -> status.value() == 409, (request, httpResponse) -> {})
        .toEntity(String.class);
  }

  ResponseEntity<ListingSearchProjection[]> search(String endpoint, String query) {
    return restClient
        .get()
        .uri("/listings/{endpoint}?query={query}&limit=10", endpoint, query)
        .retrieve()
        .toEntity(ListingSearchProjection[].class);
  }

  private static RestClient createRestClient(int port) {
    var requestFactory = new JdkClientHttpRequestFactory();
    requestFactory.setReadTimeout(ofSeconds(30));
    return RestClient.builder()
        .baseUrl("http://localhost:" + port)
        .requestFactory(requestFactory)
        .build();
  }

  record ListingRequest(String title, String description, long price, String currency) {}
}
