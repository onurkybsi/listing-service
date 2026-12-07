package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.application.TimeSource;
import com.onurkayabasi.application.TransactionRunner;
import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.domain.Reservation;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Instant;
import java.util.UUID;

public final class CancelReservation {
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationRepository reservationRepository;
  private final TimeSource timeSource;
  private final TransactionRunner transactionRunner;

  CancelReservation(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      ReservationRepository reservationRepository,
      TimeSource timeSource,
      TransactionRunner transactionRunner) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.reservationRepository = reservationRepository;
    this.timeSource = timeSource;
    this.transactionRunner = transactionRunner;
  }

  public Result execute(Command command) {
    return transactionRunner.execute(() -> {
      var listing = lockReservedListing(command);
      var reservation = findReservation(listing);
      ensureCurrentBuyer(command, reservation);
      var now = timeSource.now();
      ensureCancellable(reservation, now);
      var updatedListing = listing.release(now);
      var cancelled = reservation.cancel(now);
      reservationRepository.update(cancelled);
      listingRepository.update(updatedListing);
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), updatedListing));
      return new Result(cancelled);
    });
  }

  private Listing lockReservedListing(Command command) {
    var listing =
        listingRepository
            .findByForUpdate(command.listingId())
            .orElseThrow(() -> new NotFoundException("Listing not found: " + command.listingId()));
    if (listing.status() != ListingStatus.RESERVED) {
      throw new ConflictException("Listing is not reserved: " + listing.id());
    }
    return listing;
  }

  private Reservation findReservation(Listing listing) {
    return reservationRepository
        .findActiveBy(listing.id())
        .orElseThrow(() ->
            new IllegalStateException(
                "Reserved listing has no active reservation: " + listing.id()));
  }

  private static void ensureCurrentBuyer(Command command, Reservation reservation) {
    if (!reservation.id().equals(command.reservationId())) {
      throw new NotFoundException("Active reservation not found: " + command.reservationId());
    }
    if (!reservation.buyerId().equals(command.buyerId())) {
      throw new ForbiddenException("Only the buyer can cancel reservation: " + reservation.id());
    }
  }

  private static void ensureCancellable(Reservation reservation, Instant now) {
    if (reservation.hasExpiredAt(now)) {
      throw new ConflictException("Reservation has expired: " + reservation.id());
    }
  }

  /** Buyer identity comes from the authenticated caller; both IDs identify the targeted hold. */
  public record Command(UUID reservationId, UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
