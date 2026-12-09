package com.onurkayabasi.listingservice.domain;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static org.assertj.core.api.Assertions.assertThat;

import com.onurkayabasi.listingservice.dto.OutboxEntry;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class ListingChangedEventTest {
  private static final Currency CURRENCY = Currency.getInstance("EUR");
  private static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-05T12:00:00Z");

  @Nested
  final class ToOutboxEntry {
    @Test
    void should_ConvertToOutboxEntry() {
      // given
      var listing = listing(LISTING_ID);
      var event = ListingChangedEvent.from(EVENT_ID, listing);
      var underTest = new ListingChangedEvent(event.id(), event.occurredAt(), event.payload());

      // when
      var actual = underTest.toOutboxEntry();

      // then
      var expected =
          new OutboxEntry<>(
              EVENT_ID,
              listing.updatedAt(),
              LISTING_ID,
              "Listing",
              "listing-changed.v1",
              underTest);
      assertThat(actual).isEqualTo(expected);
    }
  }

  @Nested
  final class From {
    @ParameterizedTest
    @EnumSource(ListingStatus.class)
    void should_InitiateListingChangedEvent(ListingStatus status) {
      // given
      var updatedAt = TIMESTAMP.plusSeconds(60);
      var listing =
          new Listing(
              LISTING_ID,
              TIMESTAMP,
              updatedAt,
              SELLER_ID,
              "Mountain bicycle",
              "Used once",
              12345,
              CURRENCY,
              status,
              7);

      // when
      var actual = ListingChangedEvent.from(EVENT_ID, listing);

      // then
      var expected =
          new ListingChangedEvent(
              EVENT_ID,
              updatedAt,
              new ListingChangedEvent.Payload(
                  LISTING_ID, 7, "Mountain bicycle", "Used once", 12345, CURRENCY, status));
      assertThat(actual).isEqualTo(expected);
    }
  }
}
