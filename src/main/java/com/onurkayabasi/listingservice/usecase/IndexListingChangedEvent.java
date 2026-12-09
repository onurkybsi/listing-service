package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;

public final class IndexListingChangedEvent {
  private final ListingSearchRepository listingSearchRepository;

  IndexListingChangedEvent(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  /** Attempts indexing once. The caller handles failure recording and redelivery. */
  public IndexingResult execute(Command command) {
    var payload = command.event().payload();
    var listing =
        new ListingSearchProjection(
            payload.id(),
            payload.title(),
            payload.description(),
            payload.price(),
            payload.currency(),
            payload.status());
    return listingSearchRepository.apply(listing, payload.version());
  }

  public record Command(ListingChangedEvent event) {}
}
