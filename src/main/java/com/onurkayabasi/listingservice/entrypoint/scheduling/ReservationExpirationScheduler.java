package com.onurkayabasi.listingservice.entrypoint.scheduling;

import com.onurkayabasi.listingservice.usecase.ExpireReservations;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

final class ReservationExpirationScheduler {
  private static final Logger LOGGER =
      LoggerFactory.getLogger(ReservationExpirationScheduler.class);

  private final ExpireReservations expireReservations;
  private final ExpirationProperties properties;

  ReservationExpirationScheduler(
      ExpireReservations expireReservations, ExpirationProperties properties) {
    this.expireReservations = expireReservations;
    this.properties = properties;
  }

  @Scheduled(
      fixedDelayString = "${scheduling.reservation-expiration.fixed-delay-ms:5000}",
      initialDelayString = "${scheduling.reservation-expiration.fixed-delay-ms:5000}")
  void execute() {
    LOGGER.debug("Reservation expiration started: limit={}", properties.batchSize());
    try {
      var result =
          expireReservations.execute(new ExpireReservations.Command(properties.batchSize()));
      LOGGER.debug("Reservation expiration completed: processed={}", result.processed());
      if (result.processed() == properties.batchSize()) {
        LOGGER.warn("Reservation expiration batch full: limit={}", properties.batchSize());
      }
    } catch (RuntimeException ex) {
      LOGGER.error("Reservation expiration failed", ex);
    }
  }
}
