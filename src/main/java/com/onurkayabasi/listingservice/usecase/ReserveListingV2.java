package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class ReserveListingV2 {
  private static final Duration HOLD_DURATION = Duration.ofMinutes(15);

  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  ReserveListingV2(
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
    var listing = findListing(command.listingId());
    return switch (listing.status()) {
      case AVAILABLE ->
          transactionalExecutor.execute(
              () -> reserveAvailable(command, listing, OffsetDateTime.now(clock)));
      case RESERVED -> retryReserved(command, listing);
      case SOLD -> throw new ConflictException("Listing is not available: " + listing.id());
    };
  }

  private Listing findListing(UUID listingId) {
    return listingRepository
        .findBy(listingId)
        .orElseThrow(() -> new NotFoundException("Listing not found: " + listingId));
  }

  // This method should be executed in a transaction.
  private Result reserveAvailable(Command command, Listing listing, OffsetDateTime now) {
    var reserved = listing.reserve(now);
    if (!listingRepository.update(reserved, listing.version())) {
      throw new ConflictException("Listing has changed: " + listing.id());
    }
    var reservation =
        new Reservation(
            randomUUID(),
            now,
            now,
            listing.id(),
            command.buyerId(),
            now,
            now.plus(HOLD_DURATION),
            ReservationStatus.ACTIVE);
    reservationRepository.insert(reservation);
    outboxRepository.insert(ListingChangedEvent.from(randomUUID(), reserved).toOutboxEntry());
    return new Result(reservation);
  }

  private Result retryReserved(Command command, Listing listing) {
    var reservationOptional = reservationRepository.findActiveBy(listing.id());
    if (reservationOptional.isEmpty()) {
      var current = findListing(listing.id());
      if (current.version() != listing.version()) {
        throw new ConflictException("Listing has changed: " + listing.id());
      }
      throw new IllegalStateException(
          "Reserved listing has no active reservation: " + listing.id());
    } else {
      var reservation = reservationOptional.get();
      if (reservation.hasExpiredAt(OffsetDateTime.now(clock))) {
        return reserveExpired(command, listing, reservation);
      }
      if (!reservation.buyerId().equals(command.buyerId())) {
        throw new ConflictException("Listing is not available: " + listing.id());
      }
      return new Result(reservation);
    }
  }

  private Result reserveExpired(Command command, Listing listing, Reservation expired) {
    return transactionalExecutor.execute(() -> {
      var now = OffsetDateTime.now(clock);
      var released = listing.release(now);
      if (!listingRepository.update(released, listing.version())) {
        throw new ConflictException("Listing has changed: " + listing.id());
      }
      reservationRepository.update(expired.expire(now));
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), released).toOutboxEntry());
      return reserveAvailable(command, released, now);
    });
  }

  public record Command(UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
