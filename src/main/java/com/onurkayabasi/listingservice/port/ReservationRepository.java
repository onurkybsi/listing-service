package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.Reservation;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository {
  void insert(Reservation reservation);

  void update(Reservation reservation);

  /**
   * Finds the ACTIVE reservation for a listing, including an expired hold pending cleanup. Callers
   * must hold the listing lock in the same transaction.
   */
  Optional<Reservation> findActiveBy(UUID listingId);
}
