package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.TransactionRunner;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires package-local use-case constructors to ports; transaction and search implementations remain
 * later adapter tasks.
 */
@Configuration(proxyBeanMethods = false)
final class UseCaseConfiguration {
  @Bean
  static CancelReservation cancelReservation(
      ListingRepository listings,
      OutboxRepository outbox,
      ReservationRepository reservations,
      Clock clock,
      TransactionRunner transactions) {
    return new CancelReservation(listings, outbox, reservations, clock, transactions);
  }

  @Bean
  static CreateListing createListing(
      ListingRepository listings,
      OutboxRepository outbox,
      Clock clock,
      TransactionRunner transactions) {
    return new CreateListing(listings, outbox, clock, transactions);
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
      TransactionRunner transactions) {
    return new ReserveListing(listings, outbox, reservations, clock, transactions);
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
      TransactionRunner transactions) {
    return new UpdateListing(listings, outbox, reservations, clock, transactions);
  }
}
