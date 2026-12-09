package com.onurkayabasi.listingservice.domain;

import com.onurkayabasi.listingservice.dto.OutboxEntry;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;

public record ListingChangedEvent(UUID id, OffsetDateTime occurredAt, Payload payload) {
  public OutboxEntry<ListingChangedEvent> toOutboxEntry() {
    return new OutboxEntry<>(
        id, occurredAt, payload.id(), Listing.class.getSimpleName(), "listing-changed.v1", this);
  }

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

  public record Payload(
      UUID id,
      long version,
      String title,
      String description,
      long price,
      Currency currency,
      ListingStatus status) {}
}
