package com.onurkayabasi.listingservice.domain;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * Immutable listing snapshot. Input is validated at application entrypoints. Status transitions
 * return a new revision without changing the original snapshot.
 *
 * @param version listing revision used to order changes
 * @param price amount in the minor unit of {@code currency}, for example cents for EUR or yen for
 *     JPY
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
  /** Returns the next revision as RESERVED; only AVAILABLE listings can be reserved. */
  public Listing reserve(Instant now) {
    return transition(ListingStatus.AVAILABLE, ListingStatus.RESERVED, now);
  }

  /** Returns the next revision as AVAILABLE; only RESERVED listings can be released. */
  public Listing release(Instant now) {
    return transition(ListingStatus.RESERVED, ListingStatus.AVAILABLE, now);
  }

  /** Returns the next revision as SOLD; only RESERVED listings can be sold. */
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
