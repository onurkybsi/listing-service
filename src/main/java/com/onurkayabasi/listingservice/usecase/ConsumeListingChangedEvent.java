package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;

/** Applies a validated listing-change snapshot in one transport-independent indexing attempt. */
public final class ConsumeListingChangedEvent {
  private final ListingSearchRepository listingSearchRepository;

  ConsumeListingChangedEvent(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  /**
   * Treats applied and duplicate/older results as successful completion. Indexing exceptions
   * propagate unchanged; retry, durable failure recording and acknowledgment are added separately.
   */
  public void execute(Command command) {
    var payload = command.event().payload();
    var listing =
        new ListingSearchProjection(
            payload.id(),
            payload.title(),
            payload.description(),
            payload.price(),
            payload.currency(),
            payload.status());
    listingSearchRepository.apply(listing, payload.version());
  }

  /** Event validated at the entrypoint before command conversion. */
  public record Command(ListingChangedEvent event) {}
}
