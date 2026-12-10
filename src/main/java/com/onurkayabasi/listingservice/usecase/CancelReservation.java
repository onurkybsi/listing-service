package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class CancelReservation {
  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationExpiration reservationExpiration;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  CancelReservation(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      ReservationRepository reservationRepository,
      Clock clock,
      TransactionalExecutor transactionalExecutor) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.reservationExpiration =
        new ReservationExpiration(listingRepository, outboxRepository, reservationRepository);
    this.reservationRepository = reservationRepository;
    this.clock = clock;
    this.transactionalExecutor = transactionalExecutor;
  }

  public Result execute(Command command) {
    @Nullable Result result =
        transactionalExecutor.execute(() -> {
          var listing = lockListing(command);
          ensureReserved(listing);
          var reservation = findReservation(listing);
          ensureReservedListingByBuyer(command, reservation);
          var now = clock.instant().atOffset(UTC);
          if (reservationExpiration.expireIfNecessary(listing, reservation, now)) {
            return null;
          }
          var released = listing.release(now);
          var cancelled = reservation.cancel(now);
          reservationRepository.update(cancelled);
          listingRepository.update(released);
          outboxRepository.insert(ListingChangedEvent.from(randomUUID(), released).toOutboxEntry());
          return new Result(cancelled);
        });
    if (result == null) {
      throw new ConflictException("Reservation has expired: " + command.reservationId());
    }
    return result;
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

  private void ensureReserved(Listing listing) {
    if (listing.status() != ListingStatus.RESERVED) {
      throw new ConflictException("Listing is not reserved: " + listing.id());
    }
  }

  private void ensureReservedListingByBuyer(Command command, Reservation reservation) {
    if (!reservation.id().equals(command.reservationId())) {
      throw new ConflictException(
          "Reservation does not match the active reservation: " + command.reservationId());
    }
    if (!reservation.buyerId().equals(command.buyerId())) {
      throw new ForbiddenException("Only the buyer can cancel reservation: " + reservation.id());
    }
  }

  public record Command(UUID reservationId, UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
