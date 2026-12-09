package com.onurkayabasi.listingservice.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Transitions change only status and updatedAt.
 *
 * @param expiresAt inclusive expiry boundary
 */
public record Reservation(
    UUID id,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    UUID listingId,
    UUID buyerId,
    OffsetDateTime reservedAt,
    OffsetDateTime expiresAt,
    ReservationStatus status) {
  /** Checks inclusive expiry regardless of status. Supply post-lock time. */
  public boolean hasExpiredAt(OffsetDateTime now) {
    return !now.isBefore(expiresAt);
  }

  /** Requires ACTIVE status. The caller checks authorization and expiry. */
  public Reservation cancel(OffsetDateTime now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot cancel reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.CANCELLED);
  }

  /** Requires ACTIVE status. The caller checks payment confirmation and expiry. */
  public Reservation complete(OffsetDateTime now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot complete reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.COMPLETED);
  }

  /** Requires ACTIVE status. The caller checks expiry. */
  public Reservation expire(OffsetDateTime now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot expire reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.EXPIRED);
  }
}
