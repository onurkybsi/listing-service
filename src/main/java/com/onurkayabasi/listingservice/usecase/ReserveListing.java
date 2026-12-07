package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.application.TimeSource;
import com.onurkayabasi.application.TransactionRunner;
import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.domain.Reservation;
import com.onurkayabasi.domain.ReservationStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public final class ReserveListing {
  private static final Duration HOLD_DURATION = Duration.ofMinutes(15);

  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationRepository reservationRepository;
  private final TimeSource timeSource;
  private final TransactionRunner transactionRunner;

  ReserveListing(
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
      var listing =
          listingRepository
              .findByForUpdate(command.listingId())
              .orElseThrow(
                  () -> new NotFoundException("Listing not found: " + command.listingId()));
      var now = timeSource.now();
      return switch (listing.status()) {
        case AVAILABLE -> reserveAvailable(command, listing, now);
        case RESERVED -> retryReserved(command, listing, now);
        case SOLD -> rejectSold(listing);
      };
    });
  }

  private Result reserveAvailable(Command command, Listing listing, Instant now) {
    var updated =
        new Listing(
            listing.id(),
            listing.sellerId(),
            listing.createdAt(),
            Math.incrementExact(listing.version()),
            listing.title(),
            listing.description(),
            listing.price(),
            listing.currency(),
            ListingStatus.RESERVED,
            now);
    var reservation =
        new Reservation(
            randomUUID(),
            now,
            listing.id(),
            command.buyerId(),
            ReservationStatus.ACTIVE,
            now,
            now.plus(HOLD_DURATION),
            now);
    reservationRepository.insert(reservation);
    listingRepository.update(updated);
    outboxRepository.insert(ListingChangedEvent.from(randomUUID(), updated));
    return new Result(reservation);
  }

  private Result retryReserved(Command command, Listing listing, Instant now) {
    var reservation =
        reservationRepository
            .findBy(listing.id())
            .orElseThrow(() ->
                new IllegalStateException(
                    "Reserved listing has no active reservation: " + listing.id()));
    if (!reservation.buyerId().equals(command.buyerId()) || reservation.hasExpiredAt(now)) {
      throw new ConflictException("Listing is not available: " + listing.id());
    }
    return new Result(reservation);
  }

  private static Result rejectSold(Listing listing) {
    throw new ConflictException("Listing is not available: " + listing.id());
  }

  /** Buyer identity comes from the authenticated caller. */
  public record Command(UUID listingId, UUID buyerId) {}

  public record Result(Reservation reservation) {}
}
