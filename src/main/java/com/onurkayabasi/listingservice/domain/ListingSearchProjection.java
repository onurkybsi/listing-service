package com.onurkayabasi.listingservice.domain;

import java.util.Currency;
import java.util.UUID;

/**
 * Includes unavailable states to replace stale availability.
 *
 * @param price amount in the minor unit of {@code currency}
 */
public record ListingSearchProjection(
    UUID id,
    String title,
    String description,
    long price,
    Currency currency,
    ListingStatus status) {
  public static ListingSearchProjection from(Listing listing) {
    return new ListingSearchProjection(
        listing.id(),
        listing.title(),
        listing.description(),
        listing.price(),
        listing.currency(),
        listing.status());
  }
}
