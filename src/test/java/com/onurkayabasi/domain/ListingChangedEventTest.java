package com.onurkayabasi.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

final class ListingChangedEventTest {
    private static final Currency CURRENCY = Currency.getInstance("EUR");
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Instant TIMESTAMP = Instant.parse("2026-12-05T12:00:00Z");

    @ParameterizedTest
    @EnumSource(ListingStatus.class)
    void should_CreateEventWithListingRevision_When_ListingChanges(ListingStatus status) {
        // given
        var updatedAt = TIMESTAMP.plusSeconds(60);
        var listing =
                new Listing(
                        LISTING_ID,
                        SELLER_ID,
                        TIMESTAMP,
                        7,
                        "Mountain bicycle",
                        "Used once",
                        12345,
                        CURRENCY,
                        status,
                        updatedAt);

        // when
        var actual = ListingChangedEvent.from(EVENT_ID, listing);

        // then
        var expected =
                new ListingChangedEvent(
                        EVENT_ID,
                        updatedAt,
                        new ListingChangedEvent.Payload(
                                LISTING_ID,
                                7,
                                "Mountain bicycle",
                                "Used once",
                                12345,
                                CURRENCY,
                                status));
        assertThat(actual).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"JPY", "KWD"})
    void should_PreservePriceAndCurrency_When_MinorUnitsDifferFromCents(String currencyCode) {
        // given
        var currency = Currency.getInstance(currencyCode);
        var listing =
                new Listing(
                        LISTING_ID,
                        SELLER_ID,
                        TIMESTAMP,
                        7,
                        "Mountain bicycle",
                        "Used once",
                        4_000_000_001L,
                        currency,
                        ListingStatus.AVAILABLE,
                        TIMESTAMP.plusSeconds(60));

        // when
        var actual = ListingChangedEvent.from(EVENT_ID, listing);

        // then
        var expected =
                new ListingChangedEvent(
                        EVENT_ID,
                        TIMESTAMP.plusSeconds(60),
                        new ListingChangedEvent.Payload(
                                LISTING_ID,
                                7,
                                "Mountain bicycle",
                                "Used once",
                                4_000_000_001L,
                                currency,
                                ListingStatus.AVAILABLE));
        assertThat(actual).isEqualTo(expected);
    }
}
