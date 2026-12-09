package com.onurkayabasi.listingservice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class ListingSearchProjectionTest {
  private static final Currency CURRENCY = Currency.getInstance("EUR");
  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-05T12:00:00Z");

  @ParameterizedTest
  @EnumSource(ListingStatus.class)
  void should_InitiateListingSearchProjectionFromListing(ListingStatus status) {
    // given
    var listing =
        new Listing(
            ID,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(60),
            SELLER_ID,
            "Mountain bicycle",
            "Used once",
            12345,
            CURRENCY,
            status,
            7);

    // when
    var actual = ListingSearchProjection.from(listing);

    // then
    var expected =
        new ListingSearchProjection(ID, "Mountain bicycle", "Used once", 12345, CURRENCY, status);
    assertThat(actual).isEqualTo(expected);
  }
}
