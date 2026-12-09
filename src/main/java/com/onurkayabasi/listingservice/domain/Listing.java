package com.onurkayabasi.listingservice.domain;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * Status transitions increment the version and update updatedAt.
 *
 * @param version listing revision used to order changes
 * @param price amount in the minor unit of {@code currency}
 */
public record Listing(
    UUID id,
    UUID sellerId,
    Instant createdAt,
    long version,
    String title,
    String description,
    long price,
    Currency currency,
    ListingStatus status,
    Instant updatedAt) {
  /** Requires AVAILABLE status. */
  public Listing reserve(Instant now) {
    return transition(ListingStatus.AVAILABLE, ListingStatus.RESERVED, now);
  }

  /** Requires RESERVED status. */
  public Listing release(Instant now) {
    return transition(ListingStatus.RESERVED, ListingStatus.AVAILABLE, now);
  }

  /** Requires RESERVED status. */
  public Listing sell(Instant now) {
    return transition(ListingStatus.RESERVED, ListingStatus.SOLD, now);
  }

  private Listing transition(ListingStatus expected, ListingStatus target, Instant now) {
    if (status != expected) {
      throw new IllegalStateException("Cannot transition listing from " + status + " to " + target);
    }
    return new Listing(
        id,
        sellerId,
        createdAt,
        Math.incrementExact(version),
        title,
        description,
        price,
        currency,
        target,
        now);
  }
}
