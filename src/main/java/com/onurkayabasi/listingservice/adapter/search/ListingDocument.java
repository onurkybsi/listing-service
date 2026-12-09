package com.onurkayabasi.listingservice.adapter.search;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import java.util.Currency;
import java.util.UUID;

record ListingDocument(
    UUID id,
    long version,
    String title,
    String description,
    long price,
    String currency,
    ListingStatus status) {
  ListingSearchProjection toProjection() {
    return new ListingSearchProjection(
        id, title, description, price, Currency.getInstance(currency), status);
  }

  static ListingDocument from(ListingSearchProjection listing, long version) {
    return new ListingDocument(
        listing.id(),
        version,
        listing.title(),
        listing.description(),
        listing.price(),
        listing.currency().getCurrencyCode(),
        listing.status());
  }
}
