package com.onurkayabasi.listingservice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class ReservationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final OffsetDateTime RESERVED_AT = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Nested
  final class HasExpiredAt {
    @ParameterizedTest
    @CsvSource({"-1, false", "0, true", "1, true"})
    void should_CheckExpiryInclusively(long nanos, boolean expired) {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var reservation =
          new Reservation(
              ID,
              RESERVED_AT,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = reservation.hasExpiredAt(expiresAt.plusNanos(nanos));

      // then
      var expected = expired;
      assertThat(actual).isEqualTo(expected);
    }
  }

  @Nested
  final class Cancel {
    @Test
    void should_TransitionToCancelled() {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = RESERVED_AT.plusSeconds(60);
      var underTest =
          new Reservation(
              ID,
              RESERVED_AT,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = underTest.cancel(now);

      // then
      var expected =
          new Reservation(
              ID,
              RESERVED_AT,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.CANCELLED);
      assertThat(actual).isEqualTo(expected);
    }
  }

  @Nested
  final class Complete {
    @Test
    void should_TransitionToCompleted() {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = RESERVED_AT.plusSeconds(60);
      var underTest =
          new Reservation(
              ID,
              RESERVED_AT,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = underTest.complete(now);

      // then
      var expected =
          new Reservation(
              ID,
              RESERVED_AT,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.COMPLETED);
      assertThat(actual).isEqualTo(expected);
    }
  }

  @Nested
  final class Expire {
    @Test
    void should_TransitionToExpired() {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = expiresAt;
      var underTest =
          new Reservation(
              ID,
              RESERVED_AT,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = underTest.expire(now);

      // then
      var expected =
          new Reservation(
              ID,
              RESERVED_AT,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.EXPIRED);
      assertThat(actual).isEqualTo(expected);
    }
  }
}
