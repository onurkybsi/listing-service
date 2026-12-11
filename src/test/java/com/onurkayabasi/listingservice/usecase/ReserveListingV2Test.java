package com.onurkayabasi.listingservice.usecase;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static com.onurkayabasi.listingservice.fixture.Fixtures.reservation;
import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ReserveListingV2Test {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Mock private Clock clock;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @Mock private TransactionalExecutor transactionalExecutor;
  @InjectMocks private ReserveListingV2 underTest;

  @Nested
  final class Available {
    @Test
    void should_ReserveListingForFifteenMinutes_When_ListingIsAvailable() {
      // given
      var listing = listing(LISTING_ID);
      when(listingRepository.findBy(any())).thenReturn(Optional.of(listing));
      when(listingRepository.update(any(), anyLong())).thenReturn(true);
      stubTransactionalExecutor();
      stubClock();

      // when
      var actual = underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID));

      // then
      var expected =
          new Reservation(
              actual.reservation().id(),
              NOW,
              NOW,
              LISTING_ID,
              BUYER_ID,
              NOW,
              NOW.plusMinutes(15),
              ReservationStatus.ACTIVE);
      var expectedListing = listing.reserve(NOW);
      assertThat(actual).isEqualTo(new ReserveListingV2.Result(expected));
      var order = inOrder(listingRepository, reservationRepository, outboxRepository);
      order.verify(listingRepository).update(eq(expectedListing), anyLong());
      order.verify(reservationRepository).insert(expected);
      order
          .verify(outboxRepository)
          .insert(
              argThat(entry ->
                  entry.equals(
                      ListingChangedEvent.from(entry.id(), expectedListing).toOutboxEntry())));
    }
  }

  @Nested
  final class Reserved {
    @ParameterizedTest
    @ValueSource(longs = {1, 600})
    void should_ReturnExistingReservation_When_SameBuyerRetries(long secondsUntilExpiry) {
      // given
      var listing = listing(LISTING_ID).reserve(NOW.minusMinutes(5));
      var reservation = reservation(LISTING_ID, NOW.plusSeconds(secondsUntilExpiry));
      when(listingRepository.findBy(any())).thenReturn(Optional.of(listing));
      when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation));
      stubClock();

      // when
      var actual =
          underTest.execute(new ReserveListingV2.Command(LISTING_ID, reservation.buyerId()));

      // then
      var expected = new ReserveListingV2.Result(reservation);
      assertThat(actual).isEqualTo(expected);
      verify(reservationRepository).findActiveBy(LISTING_ID);
      verify(reservationRepository, never()).insert(any());
      verify(reservationRepository, never()).update(any());
      verify(listingRepository, never()).update(any(), anyLong());
      verifyNoInteractions(transactionalExecutor, outboxRepository);
    }

    @ParameterizedTest
    @CsvSource({"0, true", "0, false", "-1, true", "-1, false"})
    void should_ExpireReleaseAndReplaceReservation_When_ReservationHasExpired(
        long secondsUntilExpiry, boolean sameBuyer) {
      // given
      var listing = listing(LISTING_ID).reserve(NOW.minusMinutes(20));
      var previous = reservation(LISTING_ID, NOW.plusSeconds(secondsUntilExpiry));
      var buyerId = sameBuyer ? previous.buyerId() : BUYER_ID;
      when(listingRepository.findBy(any())).thenReturn(Optional.of(listing));
      when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(previous));
      when(listingRepository.update(any(), anyLong())).thenReturn(true);
      stubTransactionalExecutor();
      stubClock();

      // when
      var actual = underTest.execute(new ReserveListingV2.Command(LISTING_ID, buyerId));

      // then
      Reservation expected =
          new Reservation(
              actual.reservation().id(),
              NOW,
              NOW,
              LISTING_ID,
              buyerId,
              NOW,
              NOW.plusMinutes(15),
              ReservationStatus.ACTIVE);
      Listing expectedReleased = listing.release(NOW);
      Listing expectedReserved = expectedReleased.reserve(NOW);
      assertThat(actual).isEqualTo(new ReserveListingV2.Result(expected));
      assertThat(expected.id()).isNotEqualTo(previous.id());
      var order = inOrder(listingRepository, reservationRepository, outboxRepository);
      order.verify(reservationRepository).findActiveBy(LISTING_ID);
      // Verify expiration:
      order.verify(listingRepository).update(eq(expectedReleased), anyLong());
      order.verify(reservationRepository).update(previous.expire(NOW));
      order
          .verify(outboxRepository)
          .insert(
              argThat(entry ->
                  entry.equals(
                      ListingChangedEvent.from(entry.id(), expectedReleased).toOutboxEntry())));
      // Verify reservation:
      order.verify(listingRepository).update(eq(expectedReserved), anyLong());
      order.verify(reservationRepository).insert(expected);
      order
          .verify(outboxRepository)
          .insert(
              argThat(entry ->
                  entry.equals(
                      ListingChangedEvent.from(entry.id(), expectedReserved).toOutboxEntry())));
    }

    @Test
    void should_ReportNotFound_When_ListingDisappearsBeforeMissingReservationIsRechecked() {
      // given
      when(listingRepository.findBy(any()))
          .thenReturn(Optional.of(listing(LISTING_ID).reserve(NOW)))
          .thenReturn(Optional.empty());
      when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

      // when
      var actual =
          catchThrowable(
              () -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

      // then
      assertThat(actual)
          .isInstanceOf(NotFoundException.class)
          .hasMessage("Listing not found: " + LISTING_ID);
      verifyNoInteractions(clock, transactionalExecutor, outboxRepository);
    }

    @Test
    void should_ReportConflict_When_ReservationClosesBetweenReads() {
      // given
      var listing = listing(LISTING_ID).reserve(NOW);
      when(listingRepository.findBy(any()))
          .thenReturn(Optional.of(listing))
          .thenReturn(Optional.of(listing.release(NOW))); // It's changed between reads.
      when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

      // when
      var actual =
          catchThrowable(
              () -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

      // then
      assertThat(actual)
          .isInstanceOf(ConflictException.class)
          .hasMessage("Listing has changed: " + LISTING_ID);
      verifyNoInteractions(clock, transactionalExecutor, outboxRepository);
    }

    @Test
    void should_ReportInvalidState_When_ReservedListingHasNoActiveReservation() {
      // given
      var listing = listing(LISTING_ID).reserve(NOW);
      when(listingRepository.findBy(any())).thenReturn(Optional.of(listing));
      when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

      // when
      var actual =
          catchThrowable(
              () -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

      // then
      assertThat(actual)
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("Reserved listing has no active reservation: " + LISTING_ID);
      verifyNoInteractions(clock, transactionalExecutor, outboxRepository);
    }

    @Test
    void should_RejectReservation_When_UnexpiredReservationBelongsToAnotherBuyer() {
      // given
      when(listingRepository.findBy(any()))
          .thenReturn(Optional.of(listing(LISTING_ID).reserve(NOW)));
      when(reservationRepository.findActiveBy(any()))
          .thenReturn(Optional.of(reservation(LISTING_ID, NOW.plusSeconds(1))));
      stubClock();

      // when
      var actual =
          catchThrowable(
              () -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

      // then
      assertThat(actual)
          .isInstanceOf(ConflictException.class)
          .hasMessage("Listing is not available: " + LISTING_ID);
      verify(reservationRepository, never()).update(any());
      verify(reservationRepository, never()).insert(any());
      verifyNoInteractions(transactionalExecutor, outboxRepository);
    }
  }

  @Nested
  final class Sold {
    @Test
    void should_RejectReservation_When_ListingIsSold() {
      // given
      when(listingRepository.findBy(any()))
          .thenReturn(Optional.of(listing(LISTING_ID).reserve(NOW).sell(NOW)));

      // when
      var actual =
          catchThrowable(
              () -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

      // then
      assertThat(actual)
          .isInstanceOf(ConflictException.class)
          .hasMessage("Listing is not available: " + LISTING_ID);
      verifyNoInteractions(clock, transactionalExecutor, reservationRepository, outboxRepository);
    }
  }

  @Test
  void should_RejectReservation_When_ListingIsMissing() {
    // given
    when(listingRepository.findBy(any())).thenReturn(Optional.empty());

    // when
    var actual =
        catchThrowable(() -> underTest.execute(new ReserveListingV2.Command(LISTING_ID, BUYER_ID)));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verifyNoInteractions(clock, transactionalExecutor, reservationRepository, outboxRepository);
  }

  private void stubTransactionalExecutor() {
    when(transactionalExecutor.execute(any()))
        .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(0).get());
  }

  private void stubClock() {
    when(clock.instant()).thenReturn(NOW.toInstant());
    when(clock.getZone()).thenReturn(UTC);
  }
}
