package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

public final class UpdateListing {
  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final ReservationExpiration reservationExpiration;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  UpdateListing(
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
      return switch (listing.status()) {
        case AVAILABLE -> updateAvailable(command, listing, clock.instant());
        case RESERVED -> updateReserved(command, listing);
        case SOLD -> rejectSold(listing);
      };
    });
  }

  private Listing lockListing(Command command) {
    var listing =
        listingRepository
            .findByForUpdate(command.id())
            .orElseThrow(() -> new NotFoundException("Listing not found: " + command.id()));
    if (!listing.sellerId().equals(command.sellerId())) {
      throw new ForbiddenException("Only the seller can update listing: " + listing.id());
    }
    return listing;
  }

  private Result updateAvailable(Command command, Listing listing, Instant now) {
    var updated =
        new Listing(
            listing.id(),
            listing.sellerId(),
            listing.createdAt(),
            Math.incrementExact(listing.version()),
            command.title(),
            command.description(),
            command.price(),
            command.currency(),
            listing.status(),
            now);
    listingRepository.update(updated);
    outboxRepository.insert(ListingChangedEvent.from(randomUUID(), updated).toOutboxEntry());
    return new Result(updated);
  }

  private Result updateReserved(Command command, Listing listing) {
    var now = clock.instant();
    var reservation =
        reservationRepository
            .findActiveBy(listing.id())
            .orElseThrow(() ->
                new IllegalStateException(
                    "Reserved listing has no active reservation: " + listing.id()));
    if (!reservationExpiration.expireIfNecessary(listing, reservation, now)) {
      throw new ConflictException("Listing is not available: " + listing.id());
    }
    return updateAvailable(command, listing.release(now), now);
  }

  private static Result rejectSold(Listing listing) {
    throw new ConflictException("Listing is not available: " + listing.id());
  }

  /** Seller identity is supplied by the entrypoint; editable fields are entrypoint-validated. */
  public record Command(
      UUID id, UUID sellerId, String title, String description, long price, Currency currency) {}

  public record Result(Listing listing) {}
}
