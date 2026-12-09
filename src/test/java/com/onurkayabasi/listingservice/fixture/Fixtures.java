package com.onurkayabasi.listingservice.fixture;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/** Shared listing and reservation snapshots using a fixed fixture time. */
public final class Fixtures {
  public static final Instant NOW = Instant.parse("2026-12-08T12:00:00.123456Z");

  private Fixtures() {}

  public static Listing listing(UUID id) {
    return new Listing(
        id,
        randomUUID(),
        NOW.minusSeconds(3600),
        1,
        "Bike",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        ListingStatus.AVAILABLE,
        NOW);
  }

  public static Reservation reservation(UUID listingId, Instant expiresAt) {
    return new Reservation(
        randomUUID(),
        NOW.minusSeconds(1800),
        NOW.minusSeconds(1800),
        listingId,
        randomUUID(),
        NOW.minusSeconds(1800),
        expiresAt,
        ReservationStatus.ACTIVE);
  }
}
