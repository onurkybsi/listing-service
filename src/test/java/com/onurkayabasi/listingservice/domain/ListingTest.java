package com.onurkayabasi.listingservice.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class ListingTest {
  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Nested
  final class Reserve {
    @Test
    void should_ReturnReservedRevisionWithoutChangingOriginal_When_ListingIsAvailable() {
      // given
      var listing = listing(ListingStatus.AVAILABLE, 7);
      var now = TIMESTAMP.plusSeconds(60);

      // when
      var actual = listing.reserve(now);

      // then
      var expected =
          new Listing(
              ID,
              TIMESTAMP,
              now,
              SELLER_ID,
              "Bicycle",
              "Used once",
              4_000_000_001L,
              Currency.getInstance("JPY"),
              ListingStatus.RESERVED,
              8);
      assertThat(actual).isEqualTo(expected);
      assertThat(listing).isEqualTo(listing(ListingStatus.AVAILABLE, 7));
    }

    @ParameterizedTest
    @EnumSource(
        value = ListingStatus.class,
        names = {"RESERVED", "SOLD"})
    void should_RejectTransition_When_ListingIsNotAvailable(ListingStatus status) {
      // given
      var listing = listing(status, 7);

      // when
      var actual = catchThrowable(() -> listing.reserve(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(listing).isEqualTo(listing(status, 7));
    }

    @Test
    void should_RejectTransition_When_VersionWouldOverflow() {
      // given
      var listing = listing(ListingStatus.AVAILABLE, Long.MAX_VALUE);

      // when
      var actual = catchThrowable(() -> listing.reserve(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(ArithmeticException.class);
      assertThat(listing.version()).isEqualTo(Long.MAX_VALUE);
    }
  }

  @Nested
  final class Release {
    @Test
    void should_ReturnAvailableRevisionWithoutChangingOriginal_When_ListingIsReserved() {
      // given
      var listing = listing(ListingStatus.RESERVED, 7);
      var now = TIMESTAMP.plusSeconds(60);

      // when
      var actual = listing.release(now);

      // then
      var expected =
          new Listing(
              ID,
              TIMESTAMP,
              now,
              SELLER_ID,
              "Bicycle",
              "Used once",
              4_000_000_001L,
              Currency.getInstance("JPY"),
              ListingStatus.AVAILABLE,
              8);
      assertThat(actual).isEqualTo(expected);
      assertThat(listing).isEqualTo(listing(ListingStatus.RESERVED, 7));
    }

    @ParameterizedTest
    @EnumSource(
        value = ListingStatus.class,
        names = {"AVAILABLE", "SOLD"})
    void should_RejectTransition_When_ListingIsNotReserved(ListingStatus status) {
      // given
      var listing = listing(status, 7);

      // when
      var actual = catchThrowable(() -> listing.release(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(listing).isEqualTo(listing(status, 7));
    }

    @Test
    void should_RejectTransition_When_VersionWouldOverflow() {
      // given
      var listing = listing(ListingStatus.RESERVED, Long.MAX_VALUE);

      // when
      var actual = catchThrowable(() -> listing.release(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(ArithmeticException.class);
      assertThat(listing.version()).isEqualTo(Long.MAX_VALUE);
    }
  }

  @Nested
  final class Sell {
    @Test
    void should_ReturnSoldRevisionWithoutChangingOriginal_When_ListingIsReserved() {
      // given
      var listing = listing(ListingStatus.RESERVED, 7);
      var now = TIMESTAMP.plusSeconds(60);

      // when
      var actual = listing.sell(now);

      // then
      var expected =
          new Listing(
              ID,
              TIMESTAMP,
              now,
              SELLER_ID,
              "Bicycle",
              "Used once",
              4_000_000_001L,
              Currency.getInstance("JPY"),
              ListingStatus.SOLD,
              8);
      assertThat(actual).isEqualTo(expected);
      assertThat(listing).isEqualTo(listing(ListingStatus.RESERVED, 7));
    }

    @ParameterizedTest
    @EnumSource(
        value = ListingStatus.class,
        names = {"AVAILABLE", "SOLD"})
    void should_RejectTransition_When_ListingIsNotReserved(ListingStatus status) {
      // given
      var listing = listing(status, 7);

      // when
      var actual = catchThrowable(() -> listing.sell(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(listing).isEqualTo(listing(status, 7));
    }

    @Test
    void should_RejectTransition_When_VersionWouldOverflow() {
      // given
      var listing = listing(ListingStatus.RESERVED, Long.MAX_VALUE);

      // when
      var actual = catchThrowable(() -> listing.sell(TIMESTAMP.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(ArithmeticException.class);
      assertThat(listing.version()).isEqualTo(Long.MAX_VALUE);
    }
  }

  private static Listing listing(ListingStatus status, long version) {
    return new Listing(
        ID,
        TIMESTAMP,
        TIMESTAMP,
        SELLER_ID,
        "Bicycle",
        "Used once",
        4_000_000_001L,
        Currency.getInstance("JPY"),
        status,
        version);
  }
}
