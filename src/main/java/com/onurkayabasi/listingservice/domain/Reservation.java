package com.onurkayabasi.listingservice.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Transitions change only status and updatedAt.
 *
 * @param expiresAt inclusive expiry boundary
 */
public record Reservation(
    UUID id,
    Instant createdAt,
    Instant updatedAt,
    UUID listingId,
    UUID buyerId,
    Instant reservedAt,
    Instant expiresAt,
    ReservationStatus status) {
  /** Checks inclusive expiry regardless of status. Supply post-lock time. */
  public boolean hasExpiredAt(Instant now) {
    return !now.isBefore(expiresAt);
  }

  /** Requires ACTIVE status. The caller checks authorization and expiry. */
  public Reservation cancel(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot cancel reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.CANCELLED);
  }

  /** Requires ACTIVE status. The caller checks payment confirmation and expiry. */
  public Reservation complete(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot complete reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.COMPLETED);
  }

  /** Requires ACTIVE status. The caller checks expiry. */
  public Reservation expire(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot expire reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.EXPIRED);
  }
}
