package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class CreateListingTest {
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private Clock clock;
  @InjectMocks private CreateListing createListing;
  @Mock private ListingRepository listingRepository;
  @Mock private OutboxRepository outboxRepository;
  @Mock private TransactionalExecutor transactionalExecutor;

  @ParameterizedTest
  @ValueSource(strings = {"EUR", "JPY", "KWD"})
  void should_InsertListingAndInitialEventInTransaction_When_InputIsValid(String currencyCode) {
    // given
    var command = command(currencyCode);
    when(transactionalExecutor.execute(any()))
        .thenAnswer(invocation -> invocation.<Supplier<CreateListing.Result>>getArgument(0).get());
    when(clock.instant()).thenReturn(TIMESTAMP.toInstant());

    // when
    var actual = createListing.execute(command);

    // then
    var expected =
        new Listing(
            actual.listing().id(),
            TIMESTAMP,
            TIMESTAMP,
            SELLER_ID,
            "Mountain bicycle",
            "Used once",
            4_000_000_001L,
            Currency.getInstance(currencyCode),
            ListingStatus.AVAILABLE,
            1);
    assertThat(actual).isEqualTo(new CreateListing.Result(expected));
    assertThat(actual.listing().id()).isNotNull();
    var order = inOrder(transactionalExecutor, clock, listingRepository, outboxRepository);
    order.verify(transactionalExecutor).execute(any());
    order.verify(clock).instant();
    order.verify(listingRepository).insert(expected);
    order
        .verify(outboxRepository)
        .insert(
            argThat(entry -> {
              assertThat(entry.id()).isNotNull().isNotEqualTo(expected.id());
              assertThat(entry)
                  .isEqualTo(ListingChangedEvent.from(entry.id(), expected).toOutboxEntry());
              return true;
            }));
    verifyNoMoreInteractions(transactionalExecutor, clock, listingRepository, outboxRepository);
  }

  private static CreateListing.Command command(String currencyCode) {
    return new CreateListing.Command(
        SELLER_ID,
        "Mountain bicycle",
        "Used once",
        4_000_000_001L,
        Currency.getInstance(currencyCode));
  }
}
