package com.onurkayabasi.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

final class ReservationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final Instant RESERVED_AT = Instant.parse("2026-12-07T12:00:00Z");

  @ParameterizedTest
  @CsvSource({"-1, false", "0, true", "1, true"})
  void should_CompareExpiryInclusively_When_TimeReachesBoundary(long nanos, boolean expired) {
    // given
    var expiresAt = RESERVED_AT.plusSeconds(900);
    var reservation =
        new Reservation(
            ID,
            RESERVED_AT,
            LISTING_ID,
            BUYER_ID,
            ReservationStatus.ACTIVE,
            RESERVED_AT,
            expiresAt,
            RESERVED_AT);

    // when
    var actual = reservation.hasExpiredAt(expiresAt.plusNanos(nanos));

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
            ID, RESERVED_AT, LISTING_ID, BUYER_ID, status, RESERVED_AT, expiresAt, RESERVED_AT);

    // when
    var actual = reservation.hasExpiredAt(expiresAt);

    // then
    assertThat(actual).isTrue();
  }
}
