package com.onurkayabasi.listingservice.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

final class ReservationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final OffsetDateTime RESERVED_AT = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Nested
  final class HasExpiredAt {
    @ParameterizedTest
    @CsvSource({
      "-1, Z, false", "0, Z, true", "1, Z, true",
      "-1, +03:00, false", "0, +03:00, true", "1, +03:00, true",
      "-1, -05:00, false", "0, -05:00, true", "1, -05:00, true"
    })
    void should_CompareExpiryInclusively_When_TimeReachesBoundary(
        long nanos, String offset, boolean expired) {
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
      var actual =
          reservation.hasExpiredAt(
              expiresAt.plusNanos(nanos).withOffsetSameInstant(ZoneOffset.of(offset)));

      // then
      var expected = expired;
      assertThat(actual).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(ReservationStatus.class)
    void should_UseExpiryTime_When_ReservationHasAnyStatus(ReservationStatus status) {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var reservation =
          new Reservation(
              ID, RESERVED_AT, RESERVED_AT, LISTING_ID, BUYER_ID, RESERVED_AT, expiresAt, status);

      // when
      var actual = reservation.hasExpiredAt(expiresAt);

      // then
      assertThat(actual).isTrue();
    }
  }

  @Nested
  final class Cancel {
    @Test
    void should_ReturnCancelledSnapshotWithoutChangingOriginal_When_ReservationIsActive() {
      // given
      var createdAt = RESERVED_AT.minusSeconds(1);
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = RESERVED_AT.plusSeconds(60);
      var reservation =
          new Reservation(
              ID,
              createdAt,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = reservation.cancel(now);

      // then
      var expected =
          new Reservation(
              ID,
              createdAt,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.CANCELLED);
      assertThat(actual).isEqualTo(expected);
      assertThat(reservation)
          .isEqualTo(
              new Reservation(
                  ID,
                  createdAt,
                  RESERVED_AT,
                  LISTING_ID,
                  BUYER_ID,
                  RESERVED_AT,
                  expiresAt,
                  ReservationStatus.ACTIVE));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void should_RejectCancellation_When_ReservationIsNotActive(ReservationStatus status) {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var reservation =
          new Reservation(
              ID, RESERVED_AT, RESERVED_AT, LISTING_ID, BUYER_ID, RESERVED_AT, expiresAt, status);

      // when
      var actual = catchThrowable(() -> reservation.cancel(RESERVED_AT.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(reservation.status()).isEqualTo(status);
      assertThat(reservation.updatedAt()).isEqualTo(RESERVED_AT);
    }
  }

  @Nested
  final class Complete {
    @Test
    void should_ReturnCompletedSnapshotWithoutChangingOriginal_When_ReservationIsActive() {
      // given
      var createdAt = RESERVED_AT.minusSeconds(1);
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = RESERVED_AT.plusSeconds(60);
      var reservation =
          new Reservation(
              ID,
              createdAt,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = reservation.complete(now);

      // then
      var expected =
          new Reservation(
              ID,
              createdAt,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.COMPLETED);
      assertThat(actual).isEqualTo(expected);
      assertThat(reservation)
          .isEqualTo(
              new Reservation(
                  ID,
                  createdAt,
                  RESERVED_AT,
                  LISTING_ID,
                  BUYER_ID,
                  RESERVED_AT,
                  expiresAt,
                  ReservationStatus.ACTIVE));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void should_RejectCompletion_When_ReservationIsNotActive(ReservationStatus status) {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var reservation =
          new Reservation(
              ID, RESERVED_AT, RESERVED_AT, LISTING_ID, BUYER_ID, RESERVED_AT, expiresAt, status);

      // when
      var actual = catchThrowable(() -> reservation.complete(RESERVED_AT.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(reservation.status()).isEqualTo(status);
      assertThat(reservation.updatedAt()).isEqualTo(RESERVED_AT);
    }
  }

  @Nested
  final class Expire {
    @Test
    void should_ReturnExpiredSnapshotWithoutChangingOriginal_When_ReservationIsActive() {
      // given
      var createdAt = RESERVED_AT.minusSeconds(1);
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var now = expiresAt;
      var reservation =
          new Reservation(
              ID,
              createdAt,
              RESERVED_AT,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.ACTIVE);

      // when
      var actual = reservation.expire(now);

      // then
      var expected =
          new Reservation(
              ID,
              createdAt,
              now,
              LISTING_ID,
              BUYER_ID,
              RESERVED_AT,
              expiresAt,
              ReservationStatus.EXPIRED);
      assertThat(actual).isEqualTo(expected);
      assertThat(reservation)
          .isEqualTo(
              new Reservation(
                  ID,
                  createdAt,
                  RESERVED_AT,
                  LISTING_ID,
                  BUYER_ID,
                  RESERVED_AT,
                  expiresAt,
                  ReservationStatus.ACTIVE));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void should_RejectExpiration_When_ReservationIsNotActive(ReservationStatus status) {
      // given
      var expiresAt = RESERVED_AT.plusSeconds(900);
      var reservation =
          new Reservation(
              ID, RESERVED_AT, RESERVED_AT, LISTING_ID, BUYER_ID, RESERVED_AT, expiresAt, status);

      // when
      var actual = catchThrowable(() -> reservation.expire(RESERVED_AT.plusSeconds(60)));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
      assertThat(reservation.status()).isEqualTo(status);
      assertThat(reservation.updatedAt()).isEqualTo(RESERVED_AT);
    }
  }
}
