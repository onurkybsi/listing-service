package com.onurkayabasi.listingservice.domain;

/** Persisted listing availability; reservation expiry is rechecked by application flows. */
public enum ListingStatus {
  /** The listing is available for reservation and owner edits. */
  AVAILABLE,
  /** The listing is held by a reservation whose expiry must be checked before acting on it. */
  RESERVED,
  SOLD
}
