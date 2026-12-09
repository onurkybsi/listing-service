package com.onurkayabasi.listingservice.fixture;

import static java.util.UUID.randomUUID;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;

public final class Fixtures {
  public static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-08T12:00:00.123456Z");

  private Fixtures() {}

  public static Listing listing(UUID id) {
    return new Listing(
        id,
        NOW.minusSeconds(3600),
        NOW,
        randomUUID(),
        "Bike",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        ListingStatus.AVAILABLE,
        1);
  }

  public static Reservation reservation(UUID listingId, OffsetDateTime expiresAt) {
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
