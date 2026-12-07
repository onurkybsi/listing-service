package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.application.TimeSource;
import com.onurkayabasi.application.TransactionRunner;
import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.util.Currency;
import java.util.UUID;

public final class UpdateListing {
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final TimeSource timeSource;
  private final TransactionRunner transactionRunner;

  UpdateListing(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      TimeSource timeSource,
      TransactionRunner transactionRunner) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.timeSource = timeSource;
    this.transactionRunner = transactionRunner;
  }

  public Result execute(Command command) {
    return transactionRunner.execute(() -> {
      var listing =
          listingRepository
              .findByForUpdate(command.id())
              .orElseThrow(() -> new NotFoundException("Listing not found: " + command.id()));
      ensureUpdateable(command, listing);
      var now = timeSource.now();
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
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), updated));
      return new Result(updated);
    });
  }

  private static void ensureUpdateable(Command command, Listing listing) {
    if (!listing.sellerId().equals(command.sellerId())) {
      throw new ForbiddenException("Only the seller can update listing: " + listing.id());
    }
    if (listing.status() != ListingStatus.AVAILABLE) {
      throw new ConflictException("Listing is not available: " + listing.id());
    }
  }

  /**
   * Seller identity comes from the authenticated caller; editable fields are entrypoint-validated.
   */
  public record Command(
      UUID id, UUID sellerId, String title, String description, long price, Currency currency) {}

  public record Result(Listing listing) {}
}
