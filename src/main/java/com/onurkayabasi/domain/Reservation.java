package com.onurkayabasi.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable reservation snapshot. Input is validated at application entrypoints. Status transitions
 * return a new snapshot without changing the original.
 *
 * @param expiresAt expiry boundary, at or after which the hold is no longer valid
 */
public record Reservation(
    UUID id,
    Instant createdAt,
    UUID listingId,
    UUID buyerId,
    ReservationStatus status,
    Instant reservedAt,
    Instant expiresAt,
    Instant updatedAt) {
  /**
   * Determines whether the hold's expiry boundary has been reached, independently of its status.
   *
   * @param now authoritative current time read after acquiring the listing lock
   * @return true at or after {@link #expiresAt()}; false strictly before it
   */
  public boolean hasExpiredAt(Instant now) {
    return !now.isBefore(expiresAt);
  }

  /**
   * Returns an ACTIVE hold as CANCELLED with the supplied update time, preserving its original
   * timestamps and identities. The caller checks authorization and expiry before this transition.
   */
  public Reservation cancel(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot cancel reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, listingId, buyerId, ReservationStatus.CANCELLED, reservedAt, expiresAt, now);
  }

  /**
   * Returns an ACTIVE hold as COMPLETED with the supplied update time, preserving its original
   * timestamps and identities. The caller checks authorization and expiry before this transition.
   */
  public Reservation complete(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot complete reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, listingId, buyerId, ReservationStatus.COMPLETED, reservedAt, expiresAt, now);
  }
}
