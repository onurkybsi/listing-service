package com.onurkayabasi.listingservice.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable reservation snapshot in database column order with entrypoint-validated input.
 * Transitions change only status and updatedAt in a new snapshot.
 *
 * @param expiresAt expiry boundary, at or after which the hold is no longer valid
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
  /** Checks inclusive expiry regardless of status; callers supply post-lock time. */
  public boolean hasExpiredAt(Instant now) {
    return !now.isBefore(expiresAt);
  }

  /** Cancels an ACTIVE hold at {@code now}; the caller checks authorization and expiry. */
  public Reservation cancel(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot cancel reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.CANCELLED);
  }

  /** Completes an ACTIVE hold at {@code now}; the caller checks payment confirmation and expiry. */
  public Reservation complete(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot complete reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.COMPLETED);
  }

  /** Expires an ACTIVE hold at {@code now}; the caller verifies the expiry boundary. */
  public Reservation expire(Instant now) {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Cannot expire reservation with status " + status);
    }
    return new Reservation(
        id, createdAt, now, listingId, buyerId, reservedAt, expiresAt, ReservationStatus.EXPIRED);
  }
}
