package com.onurkayabasi.listingservice.domain;

import com.onurkayabasi.listingservice.dto.OutboxEntry;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * The topic identifies the contract version. The payload version is the listing revision.
 *
 * @param id event ID, distinct from the listing ID
 */
public record ListingChangedEvent(UUID id, Instant occurredAt, Payload payload) {
  public OutboxEntry<ListingChangedEvent> toOutboxEntry() {
    return new OutboxEntry<>(
        id, occurredAt, payload.id(), Listing.class.getSimpleName(), "listing-changed.v1", this);
  }

  /** Uses the listing's {@link Listing#updatedAt()} as the occurrence time. */
  public static ListingChangedEvent from(UUID id, Listing listing) {
    return new ListingChangedEvent(
        id,
        listing.updatedAt(),
        new Payload(
            listing.id(),
            listing.version(),
            listing.title(),
            listing.description(),
            listing.price(),
            listing.currency(),
            listing.status()));
  }

  /**
   * Event schema independent of the domain and search models.
   *
   * @param version listing revision used to reject stale updates
   * @param price amount in the minor unit of {@code currency}
   */
  public record Payload(
      UUID id,
      long version,
      String title,
      String description,
      long price,
      Currency currency,
      ListingStatus status) {}
}
