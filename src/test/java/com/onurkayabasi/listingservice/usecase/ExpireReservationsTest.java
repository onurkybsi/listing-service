package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.dto.ExpiringReservation;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ExpireReservationsTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID OTHER_LISTING_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
  private static final UUID THIRD_LISTING_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000005");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private Clock clock;
  @InjectMocks private ExpireReservations expireReservations;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @Mock private TransactionalExecutor transactionalExecutor;

  @BeforeEach
  void setUp() {
    when(transactionalExecutor.execute(any()))
        .thenAnswer(
            invocation -> invocation.<Supplier<ExpireReservations.Result>>getArgument(0).get());
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 1})
  void should_ExpireReservationInTransaction_When_PostLockTimeReachesExpiry(long nanosAfterExpiry) {
    // given
    var command = new ExpireReservations.Command(25);
    var now = TIMESTAMP.plusNanos(nanosAfterExpiry);
    var expiringReservation = expiringReservation(LISTING_ID, TIMESTAMP);
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant(), now.toInstant());
    stubExpiringReservations(List.of(expiringReservation));

    // when
    var actual = expireReservations.execute(command);

    // then
    var expected = new ExpireReservations.Result(1);
    var expectedExpired =
        new Reservation(
            expiringReservation.reservation().id(),
            TIMESTAMP.minusSeconds(900),
            now,
            LISTING_ID,
            BUYER_ID,
            TIMESTAMP.minusSeconds(900),
            TIMESTAMP,
            ReservationStatus.EXPIRED);
    var expectedListing = releasedListing(LISTING_ID, now);
    assertThat(actual).isEqualTo(expected);
    var order =
        inOrder(
            transactionalExecutor,
            clock,
            reservationRepository,
            listingRepository,
            outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(clock).instant();
    order.verify(reservationRepository).findExpiredForUpdateSkipLocked(TIMESTAMP, 25);
    order.verify(clock).instant();
    order.verify(reservationRepository).update(expectedExpired);
    order.verify(listingRepository).update(expectedListing);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry ->
                entry.equals(
                    ListingChangedEvent.from(entry.id(), expectedListing).toOutboxEntry())));
    verifyNoMoreInteractions(
        transactionalExecutor, clock, reservationRepository, listingRepository, outboxRepository);
  }

  @Test
  void should_ReturnZeroProcessed_When_NoExpiringReservationsAreReturned() {
    // given
    var command = new ExpireReservations.Command(25);
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    stubExpiringReservations(List.of());

    // when
    var actual = expireReservations.execute(command);

    // then
    var expected = new ExpireReservations.Result(0);
    assertThat(actual).isEqualTo(expected);
    verify(transactionalExecutor).execute(any());
    verify(clock).instant();
    verify(reservationRepository).findExpiredForUpdateSkipLocked(TIMESTAMP, 25);
    verifyNoMoreInteractions(transactionalExecutor, clock, reservationRepository);
    verifyNoInteractions(listingRepository, outboxRepository);
  }

  @Test
  void should_PropagateFailure_When_ExpiringReservationsCannotBeLoaded() {
    // given
    var command = new ExpireReservations.Command(25);
    var failure = new IllegalStateException("Expiring reservations could not be loaded");
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(reservationRepository.findExpiredForUpdateSkipLocked(any(), anyInt())).thenThrow(failure);

    // when
    var actual = catchThrowable(() -> expireReservations.execute(command));

    // then
    var expected = failure;
    assertThat(actual).isSameAs(expected);
    verify(transactionalExecutor).execute(any());
    verify(clock).instant();
    verify(reservationRepository).findExpiredForUpdateSkipLocked(TIMESTAMP, 25);
    verifyNoMoreInteractions(transactionalExecutor, clock, reservationRepository);
    verifyNoInteractions(listingRepository, outboxRepository);
  }

  @Test
  void should_PropagateFailureAndStopProcessing_When_LaterExpirationFails() {
    // given
    var command = new ExpireReservations.Command(25);
    var failure = new IllegalStateException("Outbox unavailable");
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    stubExpiringReservations(
        List.of(
            expiringReservation(LISTING_ID, TIMESTAMP),
            expiringReservation(OTHER_LISTING_ID, TIMESTAMP),
            expiringReservation(THIRD_LISTING_ID, TIMESTAMP)));
    doNothing().doThrow(failure).when(outboxRepository).insert(any());

    // when
    var actual = catchThrowable(() -> expireReservations.execute(command));

    // then
    var expected = failure;
    assertThat(actual).isSameAs(expected);
    verify(transactionalExecutor).execute(any());
    verify(clock, times(3)).instant();
    verify(reservationRepository).findExpiredForUpdateSkipLocked(TIMESTAMP, 25);
    verify(reservationRepository, times(2)).update(any());
    verify(listingRepository).update(releasedListing(LISTING_ID, TIMESTAMP));
    verify(listingRepository).update(releasedListing(OTHER_LISTING_ID, TIMESTAMP));
    verify(outboxRepository, times(2)).insert(any());
    verifyNoMoreInteractions(
        transactionalExecutor, clock, reservationRepository, listingRepository, outboxRepository);
  }

  private void stubExpiringReservations(List<ExpiringReservation> expiringReservations) {
    when(reservationRepository.findExpiredForUpdateSkipLocked(any(), anyInt()))
        .thenReturn(expiringReservations);
  }

  private static ExpiringReservation expiringReservation(UUID listingId, OffsetDateTime expiresAt) {
    var listing =
        new Listing(
            listingId,
            TIMESTAMP.minusSeconds(3600),
            expiresAt.minusSeconds(900),
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.RESERVED,
            7);
    var reservation =
        new Reservation(
            new UUID(0, listingId.getLeastSignificantBits() + 10),
            expiresAt.minusSeconds(900),
            expiresAt.minusSeconds(900),
            listingId,
            BUYER_ID,
            expiresAt.minusSeconds(900),
            expiresAt,
            ReservationStatus.ACTIVE);
    return new ExpiringReservation(listing, reservation);
  }

  private static Listing releasedListing(UUID listingId, OffsetDateTime now) {
    return new Listing(
        listingId,
        TIMESTAMP.minusSeconds(3600),
        now,
        SELLER_ID,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        ListingStatus.AVAILABLE,
        8);
  }
}
