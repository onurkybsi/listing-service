package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.dto.ExpiringReservation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository {
  void insert(Reservation reservation);

  void update(Reservation reservation);

  /** Finds the ACTIVE hold, including one pending expiry cleanup. Requires the listing lock. */
  Optional<Reservation> findActiveBy(UUID listingId);

  /**
   * Claims up to {@code limit} RESERVED listings with ACTIVE holds expiring at or before {@code
   * expiresAtUpperBound}, ordered by expiry then listing ID.
   *
   * <p>In the caller's READ COMMITTED transaction, lock both listing and reservation rows, skipping
   * locked rows. Concurrently superseded holds may be omitted and reconsidered in a later batch.
   * Retain locks until transaction end; callers recheck expiry with post-lock time. Listings
   * without a matching active expired hold are excluded.
   */
  List<ExpiringReservation> findExpiredForUpdateSkipLocked(Instant expiresAtUpperBound, int limit);
}
