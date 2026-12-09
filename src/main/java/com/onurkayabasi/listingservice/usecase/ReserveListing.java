package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;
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

public final class ReserveListing {
  private static final Duration HOLD_DURATION = Duration.ofMinutes(15);

  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationExpiration reservationExpiration;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  ReserveListing(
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
    return transactionalExecutor.execute(() -> {
      var listing = lockListing(command);
      var now = clock.instant().atOffset(UTC);
      return switch (listing.status()) {
        case AVAILABLE -> reserveAvailable(command, listing, now);
        case RESERVED -> retryReserved(command, listing, now);
        case SOLD -> rejectSold(listing);
      };
    });
  }

  private Listing lockListing(Command command) {
    return listingRepository
        .findByForUpdate(command.listingId())
        .orElseThrow(() -> new NotFoundException("Listing not found: " + command.listingId()));
  }

  private Result reserveAvailable(Command command, Listing listing, OffsetDateTime now) {
    var updated = listing.reserve(now);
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
    listingRepository.update(updated);
    outboxRepository.insert(ListingChangedEvent.from(randomUUID(), updated).toOutboxEntry());
    return new Result(reservation);
  }

  private Result retryReserved(Command command, Listing listing, OffsetDateTime now) {
    var reservation =
        reservationRepository
            .findActiveBy(listing.id())
            .orElseThrow(() ->
                new IllegalStateException(
                    "Reserved listing has no active reservation: " + listing.id()));
    if (reservationExpiration.expireIfNecessary(listing, reservation, now)) {
      return reserveAvailable(command, listing.release(now), now);
    }
    if (!reservation.buyerId().equals(command.buyerId())) {
      throw new ConflictException("Listing is not available: " + listing.id());
    }
    return new Result(reservation);
  }

  private static Result rejectSold(Listing listing) {
    throw new ConflictException("Listing is not available: " + listing.id());
  }

  public record Command(UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
