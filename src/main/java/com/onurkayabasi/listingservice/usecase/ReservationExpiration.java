package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Instant;

/** Shared expiry writes; the caller owns the transaction and holds the listing lock. */
final class ReservationExpiration {
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationRepository reservationRepository;

  ReservationExpiration(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      ReservationRepository reservationRepository) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.reservationRepository = reservationRepository;
  }

  /** Returns true after expiry writes, or false when the hold is still valid. */
  boolean expireIfNecessary(Listing listing, Reservation reservation, Instant now) {
    if (!reservation.hasExpiredAt(now)) {
      return false;
    }
    var released = listing.release(now);
    var expired = reservation.expire(now);
    reservationRepository.update(expired);
    listingRepository.update(released);
    outboxRepository.insert(ListingChangedEvent.from(randomUUID(), released).toOutboxEntry());
    return true;
  }
}
