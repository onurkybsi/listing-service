package com.onurkayabasi.listingservice.usecase;

import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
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
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ReserveListingTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID OTHER_BUYER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID RESERVATION_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000004");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000005");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private Clock clock;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @Mock private TransactionalExecutor transactionalExecutor;
  @InjectMocks private ReserveListing underTest;

  @BeforeEach
  void setUp() {
    when(transactionalExecutor.execute(any()))
        .thenAnswer(invocation -> invocation.<Supplier<ReserveListing.Result>>getArgument(0).get());
  }

  @Test
  void should_ReserveListingForFifteenMinutesAndInsertEventAtomically_When_ListingIsAvailable() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.AVAILABLE)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);

    // when
    var actual = underTest.execute(command);

    // then
    var expected =
        new Reservation(
            actual.reservation().id(),
            TIMESTAMP,
            TIMESTAMP,
            LISTING_ID,
            BUYER_ID,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(900),
            ReservationStatus.ACTIVE);
    var expectedListing =
        new Listing(
            LISTING_ID,
            TIMESTAMP.minusSeconds(3600),
            TIMESTAMP,
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.RESERVED,
            8);
    assertThat(actual).isEqualTo(new ReserveListing.Result(expected));
    assertThat(expected.id()).isNotNull().isNotEqualTo(LISTING_ID);
    var order =
        inOrder(
            transactionalExecutor,
            listingRepository,
            clock,
            reservationRepository,
            outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(clock).instant();
    order.verify(reservationRepository).insert(expected);
    order.verify(listingRepository).update(expectedListing);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry -> {
              assertThat(entry.id())
                  .isNotNull()
                  .isNotEqualTo(LISTING_ID)
                  .isNotEqualTo(expected.id());
              assertThat(entry)
                  .isEqualTo(ListingChangedEvent.from(entry.id(), expectedListing).toOutboxEntry());
              return true;
            }));
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository, outboxRepository);
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 600})
  void should_ReturnOriginalReservationWithoutWrites_When_CurrentBuyerRetriesBeforeExpiry(
      long secondsUntilExpiry) {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    var reservation = reservation(secondsUntilExpiry);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation));

    // when
    var actual = underTest.execute(command);

    // then
    var expected = new ReserveListing.Result(reservation);
    assertThat(actual).isEqualTo(expected);
    verifyReadOrder();
    verifyNoInteractions(outboxRepository);
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository);
  }

  @ParameterizedTest
  @CsvSource({"0, true", "0, false", "-1, true", "-1, false"})
  void should_ExpireOldReservationAndCreateNewReservation_When_ExistingReservationHasExpired(
      long secondsUntilExpiry, boolean currentBuyer) {
    // given
    var buyerId = currentBuyer ? BUYER_ID : OTHER_BUYER_ID;
    var command = new ReserveListing.Command(LISTING_ID, buyerId);
    var previous = reservation(secondsUntilExpiry);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(previous));

    // when
    var actual = underTest.execute(command);

    // then
    var expected =
        new Reservation(
            actual.reservation().id(),
            TIMESTAMP,
            TIMESTAMP,
            LISTING_ID,
            buyerId,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(900),
            ReservationStatus.ACTIVE);
    var expectedExpired =
        new Reservation(
            RESERVATION_ID,
            previous.createdAt(),
            TIMESTAMP,
            LISTING_ID,
            BUYER_ID,
            previous.reservedAt(),
            previous.expiresAt(),
            ReservationStatus.EXPIRED);
    var expectedReleased =
        new Listing(
            LISTING_ID,
            TIMESTAMP.minusSeconds(3600),
            TIMESTAMP,
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.AVAILABLE,
            8);
    var expectedReserved =
        new Listing(
            LISTING_ID,
            TIMESTAMP.minusSeconds(3600),
            TIMESTAMP,
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.RESERVED,
            9);
    assertThat(actual).isEqualTo(new ReserveListing.Result(expected));
    assertThat(actual.reservation().id()).isNotEqualTo(RESERVATION_ID);
    var order =
        inOrder(
            transactionalExecutor,
            listingRepository,
            clock,
            reservationRepository,
            outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(clock).instant();
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    order.verify(reservationRepository).update(expectedExpired);
    order.verify(listingRepository).update(expectedReleased);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry ->
                entry.equals(
                    ListingChangedEvent.from(entry.id(), expectedReleased).toOutboxEntry())));
    order.verify(reservationRepository).insert(expected);
    order.verify(listingRepository).update(expectedReserved);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry ->
                entry.equals(
                    ListingChangedEvent.from(entry.id(), expectedReserved).toOutboxEntry())));
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository, outboxRepository);
  }

  @Test
  void should_RejectReservation_When_ListingIsMissing() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(clock, reservationRepository, outboxRepository);
  }

  @Test
  void should_ReportInvalidState_When_ReservedListingHasNoActiveReservation() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Reserved listing has no active reservation: " + LISTING_ID);
    verifyReadOrder();
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectReservation_When_ListingIsReservedByAnotherBuyer() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, OTHER_BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation(600)));

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    verifyReadOrder();
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectReservation_When_ListingIsSold() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.SOLD)));
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());
    when(clock.getZone()).thenReturn(UTC);

    // when
    var actual = catchThrowable(() -> underTest.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ConflictException.class)
        .hasMessage("Listing is not available: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(reservationRepository, outboxRepository);
  }

  private static Listing listing(ListingStatus status) {
    return new Listing(
        LISTING_ID,
        TIMESTAMP.minusSeconds(3600),
        TIMESTAMP.minusSeconds(1800),
        SELLER_ID,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        status,
        7);
  }

  private static Reservation reservation(long secondsUntilExpiry) {
    var expiresAt = TIMESTAMP.plusSeconds(secondsUntilExpiry);
    var reservedAt = expiresAt.minusSeconds(900);
    return new Reservation(
        RESERVATION_ID,
        reservedAt,
        reservedAt,
        LISTING_ID,
        BUYER_ID,
        reservedAt,
        expiresAt,
        ReservationStatus.ACTIVE);
  }

  private void verifyReadOrder() {
    var order = inOrder(transactionalExecutor, listingRepository, clock, reservationRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(clock).instant();
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
  }
}
