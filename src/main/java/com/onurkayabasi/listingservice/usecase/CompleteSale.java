package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.util.UUID;

public final class CompleteSale {
  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  CompleteSale(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      ReservationRepository reservationRepository,
      Clock clock,
      TransactionalExecutor transactionalExecutor) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.reservationRepository = reservationRepository;
    this.clock = clock;
    this.transactionalExecutor = transactionalExecutor;
  }

  public Result execute(Command command) {
    return transactionalExecutor.execute(() -> {
      var listing = lockListing(command);
      ensureReserved(listing);
      var reservation = findReservation(listing);
      ensureReservedListing(command, reservation);
      var now = clock.instant().atOffset(UTC);
      var sold = listing.sell(now);
      var completed = reservation.complete(now);
      reservationRepository.update(completed);
      listingRepository.update(sold);
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), sold).toOutboxEntry());
      return new Result(completed);
    });
  }

  private Listing lockListing(Command command) {
    return listingRepository
        .findByForUpdate(command.listingId())
        .orElseThrow(() -> new NotFoundException("Listing not found: " + command.listingId()));
  }

  private Reservation findReservation(Listing listing) {
    return reservationRepository
        .findActiveBy(listing.id())
        .orElseThrow(() ->
            new IllegalStateException(
                "Reserved listing has no active reservation: " + listing.id()));
  }

  private static void ensureReserved(Listing listing) {
    if (listing.status() != ListingStatus.RESERVED) {
      throw new ConflictException("Listing is not reserved: " + listing.id());
    }
  }

  private void ensureReservedListing(Command command, Reservation reservation) {
    if (!reservation.id().equals(command.reservationId())) {
      throw new ConflictException(
          "Reservation does not match the active reservation: " + command.reservationId());
    }
  }

  public record Command(UUID reservationId, UUID listingId) {}

  public record Result(Reservation reservation) {}
}
