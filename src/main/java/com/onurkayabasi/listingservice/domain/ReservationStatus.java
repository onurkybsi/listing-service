package com.onurkayabasi.listingservice.domain;

/**
 * Persisted reservation lifecycle state; an active state alone does not guarantee an unexpired
 * hold.
 */
public enum ReservationStatus {
  /** The hold has not been closed; its expiry still determines whether it is valid. */
  ACTIVE,
  CANCELLED,
  /** The sale completed following payment confirmation before hold expiry. */
  COMPLETED,
  EXPIRED
}
