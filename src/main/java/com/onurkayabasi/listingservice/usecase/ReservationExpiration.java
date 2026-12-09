package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.OffsetDateTime;

/** Requires the caller's transaction and listing lock. */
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

  boolean expireIfNecessary(Listing listing, Reservation reservation, OffsetDateTime now) {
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
