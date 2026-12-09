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

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class CancelReservationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID OTHER_BUYER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID OTHER_RESERVATION_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000004");
  private static final UUID RESERVATION_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000005");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000006");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @InjectMocks private CancelReservation cancelReservation;
  @Mock private Clock clock;
  private boolean committed;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @Mock private TransactionalExecutor transactionalExecutor;

  @BeforeEach
  void setUp() {
    when(transactionalExecutor.execute(any()))
        .thenAnswer(invocation -> {
          var result = invocation.<Supplier<?>>getArgument(0).get();
          committed = true;
          return result;
        });
  }

  @ParameterizedTest
  @ValueSource(longs = {600_000_000_000L, 1L})
  void should_CancelReservationAndReleaseListingAtomically_When_BuyerCancelsBeforeExpiry(
      long nanosBeforeExpiry) {
    // given
    var command = command();
    var reservation = reservation(BUYER_ID);
    var now = reservation.expiresAt().minusNanos(nanosBeforeExpiry);
    stubCurrentReservation(reservation);
    when(clock.instant()).thenReturn(now.toInstant());

    // when
    var actual = cancelReservation.execute(command);

    // then
    var expected =
        new Reservation(
            RESERVATION_ID,
            TIMESTAMP.minusSeconds(300),
            now,
            LISTING_ID,
            BUYER_ID,
            TIMESTAMP.minusSeconds(300),
            TIMESTAMP.plusSeconds(600),
            ReservationStatus.CANCELLED);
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
    assertThat(actual).isEqualTo(new CancelReservation.Result(expected));
    var order =
        inOrder(
            transactionalExecutor,
            listingRepository,
            reservationRepository,
            clock,
            outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    order.verify(clock).instant();
    order.verify(reservationRepository).update(expected);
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
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, reservationRepository, clock, outboxRepository);
  }

  @Test
  void should_RejectCancellation_When_ListingIsMissing() {
    // given
    var command = command();
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(reservationRepository, clock, outboxRepository);
  }

  @ParameterizedTest
  @EnumSource(
      value = ListingStatus.class,
      names = {"AVAILABLE", "SOLD"})
  void should_RejectCancellation_When_ListingIsNotReserved(ListingStatus status) {
    // given
    var command = command();
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.of(listing(status)));

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ConflictException.class)
        .hasMessage("Listing is not reserved: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(reservationRepository, clock, outboxRepository);
  }

  @Test
  void should_ReportInvalidState_When_ReservedListingHasNoActiveReservation() {
    // given
    var command = command();
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Reserved listing has no active reservation: " + LISTING_ID);
    verifyCurrentReservationRead();
    verifyNoInteractions(clock, outboxRepository);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void should_PreserveCurrentReservation_When_CancellationTargetsAnOlderReservation(
      boolean sameBuyer) {
    // given
    var command = new CancelReservation.Command(OTHER_RESERVATION_ID, LISTING_ID, BUYER_ID);
    stubCurrentReservation(reservation(sameBuyer ? BUYER_ID : OTHER_BUYER_ID));

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ConflictException.class)
        .hasMessage("Reservation does not match the active reservation: " + OTHER_RESERVATION_ID);
    verifyCurrentReservationRead();
    verifyNoInteractions(clock, outboxRepository);
  }

  @Test
  void should_RejectCancellation_When_CallerIsNotBuyer() {
    // given
    var command = new CancelReservation.Command(RESERVATION_ID, LISTING_ID, OTHER_BUYER_ID);
    stubCurrentReservation(reservation(BUYER_ID));

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ForbiddenException.class)
        .hasMessage("Only the buyer can cancel reservation: " + RESERVATION_ID);
    verifyCurrentReservationRead();
    verifyNoInteractions(clock, outboxRepository);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 1})
  void should_RejectCancellationAfterExpiryCommits_When_ReservationHasExpired(
      long nanosAfterExpiry) {
    // given
    var command = command();
    var reservation = reservation(BUYER_ID);
    var now = reservation.expiresAt().plusNanos(nanosAfterExpiry);
    stubCurrentReservation(reservation);
    when(clock.instant()).thenReturn(now.toInstant());

    // when
    var actual = catchThrowable(() -> cancelReservation.execute(command));

    // then
    var expected =
        new Reservation(
            RESERVATION_ID,
            TIMESTAMP.minusSeconds(300),
            now,
            LISTING_ID,
            BUYER_ID,
            TIMESTAMP.minusSeconds(300),
            TIMESTAMP.plusSeconds(600),
            ReservationStatus.EXPIRED);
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
    assertThat(actual)
        .isInstanceOf(ConflictException.class)
        .hasMessage("Reservation has expired: " + RESERVATION_ID);
    assertThat(committed).isTrue();
    var order =
        inOrder(
            transactionalExecutor,
            listingRepository,
            reservationRepository,
            clock,
            outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    order.verify(clock).instant();
    order.verify(reservationRepository).update(expected);
    order.verify(listingRepository).update(expectedListing);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry -> {
              assertThat(entry)
                  .isEqualTo(ListingChangedEvent.from(entry.id(), expectedListing).toOutboxEntry());
              return true;
            }));
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, reservationRepository, clock, outboxRepository);
  }

  private void stubCurrentReservation(Reservation reservation) {
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED)));
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation));
  }

  private void verifyCurrentReservationRead() {
    var order = inOrder(listingRepository, reservationRepository);
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    verifyNoMoreInteractions(listingRepository, reservationRepository);
  }

  private static CancelReservation.Command command() {
    return new CancelReservation.Command(RESERVATION_ID, LISTING_ID, BUYER_ID);
  }

  private static Listing listing(ListingStatus status) {
    return new Listing(
        LISTING_ID,
        TIMESTAMP.minusSeconds(3600),
        TIMESTAMP.minusSeconds(300),
        SELLER_ID,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        status,
        7);
  }

  private static Reservation reservation(UUID buyerId) {
    return new Reservation(
        RESERVATION_ID,
        TIMESTAMP.minusSeconds(300),
        TIMESTAMP.minusSeconds(300),
        LISTING_ID,
        buyerId,
        TIMESTAMP.minusSeconds(300),
        TIMESTAMP.plusSeconds(600),
        ReservationStatus.ACTIVE);
  }
}
