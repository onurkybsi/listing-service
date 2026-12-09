package com.onurkayabasi.listingservice.domain;

/** ACTIVE does not guarantee an unexpired hold. */
public enum ReservationStatus {
  ACTIVE,
  CANCELLED,
  COMPLETED,
  EXPIRED
}
