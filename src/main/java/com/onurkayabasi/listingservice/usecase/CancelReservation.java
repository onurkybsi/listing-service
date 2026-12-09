package com.onurkayabasi.listingservice.usecase;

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

  /** A matching expired hold is released and committed before an expiry conflict is raised. */
  public Result execute(Command command) {
    @Nullable Result result =
        transactionalExecutor.execute(() -> {
          var listing = lockReservedListing(command);
          var reservation = findReservation(command, listing);
          var now = clock.instant();
          if (reservationExpiration.expireIfNecessary(listing, reservation, now)) {
            return null;
          }
          var updatedListing = listing.release(now);
          var cancelled = reservation.cancel(now);
          reservationRepository.update(cancelled);
          listingRepository.update(updatedListing);
          outboxRepository.insert(
              ListingChangedEvent.from(randomUUID(), updatedListing).toOutboxEntry());
          return new Result(cancelled);
        });
    // Reject only after expiry writes commit; throwing inside the callback would roll them back.
    if (result == null) {
      throw new ConflictException("Reservation has expired: " + command.reservationId());
    }
    return result;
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

  private Reservation findReservation(Command command, Listing listing) {
    var reservation =
        reservationRepository
            .findActiveBy(listing.id())
            .orElseThrow(() ->
                new IllegalStateException(
                    "Reserved listing has no active reservation: " + listing.id()));
    if (!reservation.id().equals(command.reservationId())) {
      throw new ConflictException(
          "Reservation does not match the active reservation: " + command.reservationId());
    }
    if (!reservation.buyerId().equals(command.buyerId())) {
      throw new ForbiddenException("Only the buyer can cancel reservation: " + reservation.id());
    }
    return reservation;
  }

  /** Buyer identity is supplied by the entrypoint; both IDs identify the targeted hold. */
  public record Command(UUID reservationId, UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
