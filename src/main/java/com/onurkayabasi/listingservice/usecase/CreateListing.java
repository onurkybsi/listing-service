package com.onurkayabasi.listingservice.usecase;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.application.TimeSource;
import com.onurkayabasi.application.TransactionRunner;
import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.util.Currency;
import java.util.UUID;

/** Creates an available listing and its initial outbox event atomically. */
public final class CreateListing {
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final TimeSource timeSource;
  private final TransactionRunner transactionRunner;

  public CreateListing(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      TimeSource timeSource,
      TransactionRunner transactionRunner) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.timeSource = timeSource;
    this.transactionRunner = transactionRunner;
  }

  /**
   * Saves a version-one listing followed by its snapshot event inside one transaction callback.
   *
   * @param command semantically valid input, validated by the entrypoint before conversion
   * @return the created listing after the transaction commits successfully
   */
  public Result execute(Command command) {
    return transactionRunner.execute(() -> {
      var now = timeSource.now();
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
