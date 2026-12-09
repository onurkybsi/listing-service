package com.onurkayabasi.listingservice.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
final class ReadListingTest {
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final OffsetDateTime TIMESTAMP = OffsetDateTime.parse("2026-12-07T12:00:00Z");

  @Mock private ListingRepository listingRepository;
  @InjectMocks private ReadListing readListing;

  @ParameterizedTest
  @EnumSource(ListingStatus.class)
  void should_ReturnAuthoritativeListing_When_ListingExists(ListingStatus status) {
    // given
    var command = new ReadListing.Command(LISTING_ID);
    var listing =
        new Listing(
            LISTING_ID,
            TIMESTAMP,
            TIMESTAMP.plusSeconds(60),
            SELLER_ID,
            "Bicycle",
            "Used once",
            12345,
            Currency.getInstance("EUR"),
            status,
            7);
    when(listingRepository.findBy(any())).thenReturn(Optional.of(listing));

    // when
    var actual = readListing.execute(command);

    // then
    var expected = new ReadListing.Result(listing);
    assertThat(actual).isEqualTo(expected);
    verify(listingRepository).findBy(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
  }

  @Test
  void should_RejectRead_When_ListingIsMissing() {
    // given
    var command = new ReadListing.Command(LISTING_ID);
    when(listingRepository.findBy(any())).thenReturn(Optional.empty());

    // when
    var actual = catchThrowable(() -> readListing.execute(command));

    // then
    assertThat(actual)
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Listing not found: " + LISTING_ID);
    verify(listingRepository).findBy(LISTING_ID);
    verifyNoMoreInteractions(listingRepository);
  }
}
