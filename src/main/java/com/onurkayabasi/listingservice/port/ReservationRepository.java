package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.dto.ExpiringReservation;
import java.time.OffsetDateTime;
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
   * <p>Requires a READ COMMITTED transaction. Locks both rows until transaction end, skipping
   * locked rows. Superseded holds may be deferred to a later batch. Recheck expiry with post-lock
   * time.
   */
  List<ExpiringReservation> findExpiredForUpdateSkipLocked(
      OffsetDateTime expiresAtUpperBound, int limit);
}
