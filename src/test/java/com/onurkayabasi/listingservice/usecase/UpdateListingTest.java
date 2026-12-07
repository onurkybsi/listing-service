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
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.time.Instant;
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
  private static final Instant TIMESTAMP = Instant.parse("2026-12-07T12:00:00Z");

  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private TimeSource timeSource;
  @Mock private TransactionRunner transactionRunner;
  @InjectMocks private UpdateListing updateListing;

  @BeforeEach
  void setUp() {
    when(transactionRunner.execute(any()))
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
    when(timeSource.now()).thenReturn(TIMESTAMP.plusSeconds(120));

    // when
    var actual = updateListing.execute(command);

    // then
    var expected =
        new Listing(
            LISTING_ID,
            SELLER_ID,
            TIMESTAMP,
            8,
            "Updated bicycle",
            "New description",
            4_000_000_001L,
            Currency.getInstance(currencyCode),
            ListingStatus.AVAILABLE,
            TIMESTAMP.plusSeconds(120));
    assertThat(actual).isEqualTo(new UpdateListing.Result(expected));
    var order = inOrder(transactionRunner, listingRepository, timeSource, outboxRepository);
    order.verify(transactionRunner).execute(any());
    order.verify(listingRepository).findByForUpdate(LISTING_ID);
    order.verify(timeSource).now();
    order.verify(listingRepository).update(expected);
    order
        .verify(outboxRepository)
        .insert(
            argThat(event -> {
              assertThat(event.id()).isNotNull().isNotEqualTo(LISTING_ID);
              assertThat(event).isEqualTo(ListingChangedEvent.from(event.id(), expected));
              return true;
            }));
    verifyNoMoreInteractions(transactionRunner, listingRepository, timeSource, outboxRepository);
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
    verifyNoInteractions(timeSource, outboxRepository);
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
    verifyNoInteractions(timeSource, outboxRepository);
  }

  @ParameterizedTest
  @EnumSource(
      value = ListingStatus.class,
      names = {"RESERVED", "SOLD"})
  void should_RejectUpdate_When_ListingIsUnavailable(ListingStatus status) {
    // given
    var command = command("EUR");
    when(listingRepository.findByForUpdate(any())).thenReturn(Optional.of(listing(status, 7)));

    // when
    var actual = catchThrowable(() -> updateListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(ConflictException.class)
        .hasMessage("Listing is not available: " + LISTING_ID);
    verify(listingRepository).findByForUpdate(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
    verifyNoInteractions(timeSource, outboxRepository);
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
        SELLER_ID,
        TIMESTAMP,
        version,
        "Bicycle",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        status,
        TIMESTAMP.plusSeconds(60));
  }
}
