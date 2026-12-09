package com.onurkayabasi.listingservice.domain;

/** Reservation expiry must be rechecked before acting on RESERVED listings. */
public enum ListingStatus {
  AVAILABLE,
  RESERVED,
  SOLD
}
