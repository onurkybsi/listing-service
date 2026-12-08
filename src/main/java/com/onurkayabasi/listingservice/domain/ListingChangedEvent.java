package com.onurkayabasi.listingservice.domain;

import com.onurkayabasi.listingservice.dto.OutboxEntry;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * Listing-change event with a dedicated snapshot payload. Contract versions are identified by
 * topic; the payload's version is the listing revision.
 *
 * @param id unique event identity, distinct from the listing identity in the payload
 */
public record ListingChangedEvent(UUID id, Instant occurredAt, Payload payload) {
  public OutboxEntry<ListingChangedEvent> toOutboxEntry() {
    return new OutboxEntry<>(
        id, occurredAt, payload.id(), Listing.class.getSimpleName(), "listing-changed.v1", this);
  }

  /**
   * Copies the listing into an event payload without changing its price or currency.
   *
   * @return event whose occurrence time is the listing's {@link Listing#updatedAt()}
   */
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
   * Shared listing snapshot whose fields evolve independently of the domain and search models.
   *
   * @param version listing revision used to prevent stale indexing updates
   * @param price amount in the minor unit of {@code currency}, for example cents for EUR or yen for
   *     JPY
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
