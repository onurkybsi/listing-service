package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.time.Clock;
import java.util.Currency;
import java.util.UUID;

public final class CreateListing {
  private final Clock clock;
  private final ListingRepository listingRepository;
  private final OutboxRepository outboxRepository;
  private final TransactionalExecutor transactionalExecutor;

  CreateListing(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      Clock clock,
      TransactionalExecutor transactionalExecutor) {
    this.listingRepository = listingRepository;
    this.outboxRepository = outboxRepository;
    this.clock = clock;
    this.transactionalExecutor = transactionalExecutor;
  }

  public Result execute(Command command) {
    return transactionalExecutor.execute(() -> {
      var now = clock.instant().atOffset(UTC);
      var listing =
          new Listing(
              randomUUID(),
              now,
              now,
              command.sellerId(),
              command.title(),
              command.description(),
              command.price(),
              command.currency(),
              ListingStatus.AVAILABLE,
              1);
      listingRepository.insert(listing);
      outboxRepository.insert(ListingChangedEvent.from(randomUUID(), listing).toOutboxEntry());
      return new Result(listing);
    });
  }

  /** Price is in the currency's minor unit. */
  public record Command(
      UUID sellerId, String title, String description, long price, Currency currency) {}

  public record Result(Listing listing) {}
}
