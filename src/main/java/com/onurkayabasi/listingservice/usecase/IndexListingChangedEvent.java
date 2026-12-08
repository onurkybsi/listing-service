package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;

/** Shared indexing operation for consumption and direct operator retries. */
public final class IndexListingChangedEvent {
  private final ListingSearchRepository listingSearchRepository;

  IndexListingChangedEvent(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  /**
   * Attempts indexing once, returning the actual outcome and propagating every failure. Callers own
   * failure recording and redelivery.
   */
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

  /** Event validated using its original topic's contract by the entrypoint. */
  public record Command(ListingChangedEvent event) {}
}
