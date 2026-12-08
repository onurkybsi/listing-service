package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionRunner;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.time.Clock;
import java.util.Currency;
import java.util.UUID;

/** Creates an available listing and its initial outbox event atomically. */
public final class CreateListing {
  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final TransactionRunner transactionRunner;

  public CreateListing(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      Clock clock,
      TransactionRunner transactionRunner) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.clock = clock;
    this.transactionRunner = transactionRunner;
  }

  /** Inserts listing and initial event atomically using one application-clock timestamp. */
  public Result execute(Command command) {
    return transactionRunner.execute(() -> {
      var now = clock.instant();
      var listing =
          new Listing(
              randomUUID(),
              command.sellerId(),
              now,
              1,
              command.title(),
              command.description(),
              command.price(),
              command.currency(),
              ListingStatus.AVAILABLE,
              now);
      listingRepository.insert(listing);
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), listing));
      return new Result(listing);
    });
  }

  /**
   * Validated listing input; price is expressed in the currency's minor unit.
   *
   * @param sellerId authenticated seller identity supplied by the entrypoint
   */
  public record Command(
      UUID sellerId, String title, String description, long price, Currency currency) {}

  /** Committed listing snapshot, including its generated identity and initial revision. */
  public record Result(Listing listing) {}
}
