package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.port.FailedEventRepository;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
final class UseCaseConfiguration {
  private UseCaseConfiguration() {}

  @Bean
  static CancelReservation cancelReservation(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new CancelReservation(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static CompleteSale completeSale(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new CompleteSale(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static CreateListing createListing(
      ListingRepository listings,
      OutboxRepository outbox,
      Clock clock,
      TransactionalExecutor transactions) {
    return new CreateListing(listings, outbox, clock, transactions);
  }

  @Bean
  static ExpireReservations expireReservations(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new ExpireReservations(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static IndexListingChangedEvent indexListingChangedEvent(ListingSearchRepository search) {
    return new IndexListingChangedEvent(search);
  }

  @Bean
  static RecordFailedEvent<Object> recordFailedEvent(FailedEventRepository failures) {
    return new RecordFailedEvent<>(failures);
  }

  @Bean
  static ReadListing readListing(ListingRepository listings) {
    return new ReadListing(listings);
  }

  @Bean
  static ReserveListing reserveListing(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new ReserveListing(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static ReserveListingV2 reserveListingV2(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new ReserveListingV2(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static SearchListings searchListings(ListingSearchRepository search) {
    return new SearchListings(search);
  }

  @Bean
  static UpdateListing updateListing(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionalExecutor transactions) {
    return new UpdateListing(listings, outbox, reservations, clock, transactions);
  }
}
