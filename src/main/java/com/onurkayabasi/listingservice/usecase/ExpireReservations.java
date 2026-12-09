package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;

public final class ExpireReservations {
  private final Clock clock;
  private final ReservationExpiration reservationExpiration;
  private final ReservationRepository reservationRepository;
  private final TransactionalExecutor transactionalExecutor;

  ExpireReservations(
      ListingRepository listingRepository,
      OutboxRepository outboxRepository,
      ReservationRepository reservationRepository,
      Clock clock,
      TransactionalExecutor transactionalExecutor) {
    this.reservationExpiration =
        new ReservationExpiration(listingRepository, outboxRepository, reservationRepository);
    this.reservationRepository = reservationRepository;
    this.clock = clock;
    this.transactionalExecutor = transactionalExecutor;
  }

  public Result execute(Command command) {
    return transactionalExecutor.execute(() -> {
      var expiring =
          reservationRepository.findExpiredForUpdateSkipLocked(
              clock.instant().atOffset(UTC), command.limit());
      expiring.forEach(e ->
          reservationExpiration.expireIfNecessary(
              e.listing(), e.reservation(), clock.instant().atOffset(UTC)));
      return new Result(expiring.size());
    });
  }

  public record Command(int limit) {}

  public record Result(int processed) {}
}
