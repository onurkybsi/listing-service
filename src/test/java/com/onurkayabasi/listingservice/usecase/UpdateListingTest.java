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
final class UpdateListingTest {
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private Clock clock;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private ReservationRepository reservationRepository;
  @Mock private TransactionalExecutor transactionalExecutor;
  @InjectMocks private UpdateListing updateListing;

  @BeforeEach
  void setUp() {
    when(transactionalExecutor.execute(any()))
        .thenAnswer(invocation -> invocation.<Supplier<UpdateListing.Result>>getArgument(0).get());
  }

  @ParameterizedTest
  @ValueSource(strings = {"EUR", "JPY", "KWD"})
  void should_UpdateListingAndInsertEventAtomically_When_SellerOwnsAvailableListing(
      String currencyCode) {
    // given
    var command = command(currencyCode);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.AVAILABLE, 7)));
    when(clock.instant()).thenReturn(TIMESTAMP.plusSeconds(120).toInstant());

    // when
    var actual = updateListing.execute(command);

    // then
    var expected =
        new Listing(
            LISTING_ID,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(120),
            SELLER_ID,
            "Updated bicycle",
            "New description",
            4_000_000_001L,
            Currency.getInstance(currencyCode),
            ListingStatus.AVAILABLE,
            8);
    assertThat(actual).isEqualTo(new UpdateListing.Result(expected));
    var order = inOrder(transactionalExecutor, listingRepository, clock, outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(clock).instant();
    order.verify(listingRepository).update(expected);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry -> {
              assertThat(entry.id()).isNotNull().isNotEqualTo(LISTING_ID);
              return entry.equals(ListingChangedEvent.from(entry.id(), expected).toOutboxEntry());
            }));
    verifyNoMoreInteractions(transactionalExecutor, listingRepository, clock, outboxRepository);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 1})
  void should_ExpireReservationAndUpdateListing_When_SellerEditsAfterExpiry(long nanosAfterExpiry) {
    // given
    var command = command("JPY");
    var previous = reservation();
    var now = previous.expiresAt().plusNanos(nanosAfterExpiry);
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED, 7)));
    when(clock.getZone()).thenReturn(UTC);
    when(clock.instant()).thenReturn(now.toInstant());
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(previous));

    // when
    var actual = updateListing.execute(command);

    // then
    var expected =
        new Listing(
            LISTING_ID,
            TIMESTAMP,
            now,
            SELLER_ID,
            "Updated bicycle",
            "New description",
            4_000_000_001L,
            Currency.getInstance("JPY"),
            ListingStatus.AVAILABLE,
            9);
    var expectedReleased =
        new Listing(
            LISTING_ID,
            TIMESTAMP,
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
            previous.id(),
            previous.createdAt(),
            now,
            LISTING_ID,
            previous.buyerId(),
            previous.reservedAt(),
            previous.expiresAt(),
            ReservationStatus.EXPIRED);
    assertThat(actual).isEqualTo(new UpdateListing.Result(expected));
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
    order.verify(clock).getZone();
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    order.verify(reservationRepository).update(expectedExpired);
    order.verify(listingRepository).update(expectedReleased);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry ->
                entry.equals(
                    ListingChangedEvent.from(entry.id(), expectedReleased).toOutboxEntry())));
    order.verify(listingRepository).update(expected);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry ->
                entry.equals(ListingChangedEvent.from(entry.id(), expected).toOutboxEntry())));
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository, outboxRepository);
  }

  @Test
  void should_RejectUpdate_When_ListingIsMissing() {
    // given
    var command = command("EUR");
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(clock, outboxRepository);
  }

  @ParameterizedTest
  @EnumSource(ListingStatus.class)
  void should_RejectUpdateBeforeCheckingAvailability_When_CallerIsNotSeller(ListingStatus status) {
    // given
    var command =
        new UpdateListing.Command(
            LISTING_ID,
            UUID.randomUUID(),
            "Updated bicycle",
            "New description",
            12345,
            Currency.getInstance("EUR"));
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.of(listing(status, 7)));

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ForbiddenException.class)
        .hasMessage("Only the seller can update listing: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(clock, outboxRepository);
  }

  @Test
  void should_ReportInvalidState_When_ReservedListingHasNoActiveReservation() {
    // given
    var command = command("EUR");
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED, 7)));
    when(clock.getZone()).thenReturn(UTC);
    when(clock.instant()).thenReturn(TIMESTAMP.plusSeconds(120).toInstant());
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Reserved listing has no active reservation: " + LISTING_ID);
    var order = inOrder(transactionalExecutor, listingRepository, clock, reservationRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(clock).instant();
    order.verify(clock).getZone();
    order.verify(reservationRepository).findActiveBy(LISTING_ID);
    verifyNoMoreInteractions(
        transactionalExecutor, listingRepository, clock, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectUpdateWithoutWrites_When_ReservationIsUnexpired() {
    // given
    var command = command("EUR");
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.RESERVED, 7)));
    when(clock.getZone()).thenReturn(UTC);
    when(clock.instant()).thenReturn(TIMESTAMP.plusSeconds(120).toInstant());
    when(reservationRepository.findActiveBy(any())).thenReturn(Optional.of(reservation()));

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verify(reservationRepository).findActiveBy(LISTING_ID);
    verifyNoMoreInteractions(listingRepository, reservationRepository);
    verifyNoInteractions(outboxRepository);
  }

  @Test
  void should_RejectUpdate_When_ListingIsSold() {
    // given
    var command = command("EUR");
    when(listingRepository.findByForUpdate(any()))
        .thenReturn(Optional.of(listing(ListingStatus.SOLD, 7)));

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(clock, reservationRepository, outboxRepository);
  }

  private static Reservation reservation() {
    return new Reservation(
        UUID.fromString("00000000-0000-0000-0000-000000000003"),
        TIMESTAMP,
        TIMESTAMP,
        LISTING_ID,
        UUID.fromString("00000000-0000-0000-0000-000000000004"),
        TIMESTAMP,
        TIMESTAMP.plusSeconds(900),
        ReservationStatus.ACTIVE);
  }

  private static UpdateListing.Command command(String currencyCode) {
    return new UpdateListing.Command(
        LISTING_ID,
        SELLER_ID,
        "Updated bicycle",
        "New description",
        4_000_000_001L,
        Currency.getInstance(currencyCode));
  }

  private static Listing listing(ListingStatus status, long version) {
    return new Listing(
        LISTING_ID,
        TIMESTAMP,
        TIMESTAMP.plusSeconds(60),
        SELLER_ID,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        status,
        version);
  }
}
