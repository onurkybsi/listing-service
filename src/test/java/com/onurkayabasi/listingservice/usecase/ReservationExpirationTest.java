package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ReservationExpirationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID RESERVATION_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @InjectMocks private ReservationExpiration reservationExpiration;
  @Mock private ReservationRepository reservationRepository;

  @ParameterizedTest
  @ValueSource(longs = {0, 1})
  void should_ExpireReservationAndReleaseListing_When_ExpiryBoundaryHasBeenReached(
      long nanosAfterExpiry) {
    // given
    var listing = listing();
    var reservation = reservation();
    var now = reservation.expiresAt().plusNanos(nanosAfterExpiry);

    // when
    var actual = reservationExpiration.expireIfNecessary(listing, reservation, now);

    // then
    var expected = true;
    var expectedListing =
        new Listing(
            LISTING_ID,
            TIMESTAMP.minusSeconds(3600),
            now,
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.AVAILABLE,
            8);
    var expectedExpired =
        new Reservation(
            RESERVATION_ID,
            TIMESTAMP.minusSeconds(901),
            now,
            LISTING_ID,
            BUYER_ID,
            TIMESTAMP.minusSeconds(900),
            TIMESTAMP,
            ReservationStatus.EXPIRED);
    assertThat(actual).isEqualTo(expected);
    assertThat(listing).isEqualTo(listing());
    assertThat(reservation).isEqualTo(reservation());
    var order = inOrder(reservationRepository, listingRepository, outboxRepository);
    order.verify(reservationRepository).update(expectedExpired);
    order.verify(listingRepository).update(expectedListing);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry -> {
              assertThat(entry.id())
                  .isNotNull()
                  .isNotEqualTo(LISTING_ID)
                  .isNotEqualTo(RESERVATION_ID);
              assertThat(entry)
                  .isEqualTo(ListingChangedEvent.from(entry.id(), expectedListing).toOutboxEntry());
              return true;
            }));
    verifyNoMoreInteractions(reservationRepository, listingRepository, outboxRepository);
  }

  @Test
  void should_LeaveReservationUnchanged_When_ExpiryIsOneNanosecondAway() {
    // given
    var listing = listing();
    var reservation = reservation();

    // when
    var actual =
        reservationExpiration.expireIfNecessary(
            listing, reservation, reservation.expiresAt().minusNanos(1));

    // then
    var expected = false;
    assertThat(actual).isEqualTo(expected);
    verifyNoInteractions(reservationRepository, listingRepository, outboxRepository);
  }

  private static Listing listing() {
    return new Listing(
        LISTING_ID,
        TIMESTAMP.minusSeconds(3600),
        TIMESTAMP.minusSeconds(900),
        SELLER_ID,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        ListingStatus.RESERVED,
        7);
  }

  private static Reservation reservation() {
    return new Reservation(
        RESERVATION_ID,
        TIMESTAMP.minusSeconds(901),
        TIMESTAMP.minusSeconds(900),
        LISTING_ID,
        BUYER_ID,
        TIMESTAMP.minusSeconds(900),
        TIMESTAMP,
        ReservationStatus.ACTIVE);
  }
}
