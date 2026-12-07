package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.application.TimeSource;
import com.onurkayabasi.application.TransactionRunner;
import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.ListingChangedEvent;
import com.onurkayabasi.domain.ListingStatus;
import com.onurkayabasi.domain.Reservation;
import com.onurkayabasi.domain.ReservationStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Instant;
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
  private static final Instant TIMESTAMP = Instant.parse("2026-12-07T12:00:00Z");

  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @InjectMocks private ReserveListing reserveListing;
  @Mock private TimeSource timeSource;
  @Mock private TransactionRunner transactionRunner;

  @BeforeEach
  void setUp() {
    when(transactionRunner.execute(any()))
        .thenAnswer(invocation -> invocation.<Supplier<ReserveListing.Result>>getArgument(0).get());
  }

  @Test
  void should_CreateFifteenMinuteHoldAndEventAtomically_When_ListingIsAvailable() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.AVAILABLE)));
    when(timeSource.now()).thenReturn(TIMESTAMP);

    // when
    var actual = reserveListing.execute(command);

    // then
    var expected =
        new Reservation(
            actual.reservation().id(),
            TIMESTAMP,
            LISTING_ID,
            BUYER_ID,
            ReservationStatus.ACTIVE,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(900),
            TIMESTAMP);
    var expectedListing =
        new Listing(
            LISTING_ID,
            SELLER_ID,
            TIMESTAMP.minusSeconds(3600),
            8,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            ListingStatus.RESERVED,
            TIMESTAMP);
    assertThat(actual).isEqualTo(new ReserveListing.Result(expected));
    assertThat(expected.id()).isNotNull().isNotEqualTo(LISTING_ID);
    var order =
        inOrder(
            transactionRunner,
            listingRepository,
            timeSource,
            reservationRepository,
            outboxRepository);
    order.verify(transactionRunner).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(timeSource).now();
    order.verify(reservationRepository).insert(expected);
    order.verify(listingRepository).update(expectedListing);
    order
        .verify(outboxRepository)
        .insert(
            argThat(event -> {
              assertThat(event.id())
                  .isNotNull()
                  .isNotEqualTo(LISTING_ID)
                  .isNotEqualTo(expected.id());
              assertThat(event).isEqualTo(ListingChangedEvent.from(event.id(), expectedListing));
              return true;
            }));
    verifyNoMoreInteractions(
        transactionRunner, listingRepository, timeSource, reservationRepository, outboxRepository);
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 600})
  void should_ReturnOriginalHoldWithoutWrites_When_CurrentBuyerRetriesBeforeExpiry(
      long secondsUntilExpiry) {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    var reservation = reservation(secondsUntilExpiry);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(timeSource.now()).thenReturn(TIMESTAMP);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation));

    // when
    var actual = reserveListing.execute(command);

    // then
    var expected = new ReserveListing.Result(reservation);
    assertThat(actual).isEqualTo(expected);
    verifyReadOrder();
    verifyNoInteractions(outboxRepository);
    verifyNoMoreInteractions(
        transactionRunner, listingRepository, timeSource, reservationRepository);
  }

  @Test
  void should_RejectReservation_When_ListingIsMissing() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> reserveListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(timeSource, reservationRepository, outboxRepository);
  }

  @Test
  void should_ReportInvalidState_When_ReservedListingHasNoActiveHold() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(timeSource.now()).thenReturn(TIMESTAMP);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> reserveListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Reserved listing has no active reservation: " + LISTING_ID);
    verifyReadOrder();
    verifyNoMoreInteractions(
        transactionRunner, listingRepository, timeSource, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectReservation_When_AnotherBuyerHoldsListing() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, OTHER_BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(timeSource.now()).thenReturn(TIMESTAMP);
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation(600)));

    // when
    var actual = catchThrowable(() -> reserveListing.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    verifyReadOrder();
    verifyNoMoreInteractions(
        transactionRunner, listingRepository, timeSource, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @ParameterizedTest
  @CsvSource({"0, true", "0, false", "-1, true", "-1, false"})
  void should_RejectReservationWithoutWrites_When_ExistingHoldHasExpired(
      long secondsUntilExpiry, boolean currentBuyer) {
    // given
    var command = new ReserveListing.Command(LISTING_ID, currentBuyer ? BUYER_ID : OTHER_BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(timeSource.now()).thenReturn(TIMESTAMP);
    when(reservationRepository.findActiveBy(any()))
        .thenReturn(Optional.of(reservation(secondsUntilExpiry)));

    // when
    var actual = catchThrowable(() -> reserveListing.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    verifyReadOrder();
    verifyNoMoreInteractions(
        transactionRunner, listingRepository, timeSource, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectReservation_When_ListingIsSold() {
    // given
    var command = new ReserveListing.Command(LISTING_ID, BUYER_ID);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.SOLD)));
    when(timeSource.now()).thenReturn(TIMESTAMP);

    // when
    var actual = catchThrowable(() -> reserveListing.execute(command));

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
        SELLER_ID,
        TIMESTAMP.minusSeconds(3600),
        7,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        status,
        TIMESTAMP.minusSeconds(1800));
  }

  private static Reservation reservation(long secondsUntilExpiry) {
    var expiresAt = TIMESTAMP.plusSeconds(secondsUntilExpiry);
    var reservedAt = expiresAt.minusSeconds(900);
    return new Reservation(
        RESERVATION_ID,
        reservedAt,
        LISTING_ID,
        BUYER_ID,
        ReservationStatus.ACTIVE,
        reservedAt,
        expiresAt,
        reservedAt);
  }

  private void verifyReadOrder() {
    var order = inOrder(transactionRunner, listingRepository, timeSource, reservationRepository);
    order.verify(transactionRunner).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(timeSource).now();
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
  }
}
