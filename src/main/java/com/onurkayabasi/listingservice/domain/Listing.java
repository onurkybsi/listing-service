package com.onurkayabasi.listingservice.domain;

import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;

/**
 * Immutable snapshot of a seller's listing.
 *
 * @param price amount in the minor unit of {@code currency}
 */
public record Listing(
    UUID id,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    UUID sellerId,
    String title,
    String description,
    long price,
    Currency currency,
    ListingStatus status,
    long version) {
  /** Requires AVAILABLE status. */
  public Listing reserve(OffsetDateTime now) {
    return transition(ListingStatus.AVAILABLE, ListingStatus.RESERVED, now);
  }

  /** Requires RESERVED status. */
  public Listing release(OffsetDateTime now) {
    return transition(ListingStatus.RESERVED, ListingStatus.AVAILABLE, now);
  }

  /** Requires RESERVED status. */
  public Listing sell(OffsetDateTime now) {
    return transition(ListingStatus.RESERVED, ListingStatus.SOLD, now);
  }

  private Listing transition(ListingStatus expected, ListingStatus target, OffsetDateTime now) {
    if (status != expected) {
      throw new IllegalStateException("Cannot transition listing from " + status + " to " + target);
    }
    return new Listing(
        id,
        createdAt,
        now,
        sellerId,
        title,
        description,
        price,
        currency,
        target,
        Math.incrementExact(version));
  }
}
