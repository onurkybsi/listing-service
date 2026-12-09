package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static com.onurkayabasi.listingservice.fixture.Fixtures.reservation;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doAnswer;

import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import com.onurkayabasi.listingservice.usecase.CompleteSale;
import com.onurkayabasi.listingservice.usecase.CreateListing;
import com.onurkayabasi.listingservice.usecase.ExpireReservations;
import com.onurkayabasi.listingservice.usecase.ReserveListing;
import java.sql.SQLException;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@Import(TransactionWiringIntegrationTest.FlowConfiguration.class)
final class TransactionWiringIntegrationTest extends PostgresIntegrationTest {
  @MockitoSpyBean private Clock clock;
  @Autowired private CompleteSale completeSale;
  @Autowired private ExpireReservations expireReservations;
  @Autowired private ListingRepository listings;
  @Autowired private ReservationRepository reservations;
  @MockitoBean private ListingSearchRepository search;
  @Autowired private ReserveListing underTest;

  @Test
  void should_UsePostLockClockForExpiry_When_ReservingExistingHold() {
    // given
    var listing = listing(randomUUID()).reserve(NOW.minusSeconds(1800));
    var reservation = reservation(listing.id(), NOW.plusSeconds(1));
    listings.insert(listing);
    reservations.insert(reservation);
    var postLockTime = NOW.plusSeconds(2);
    doAnswer(
            invocation -> {
              try (var connection = connection(true)) {
                var failure = catchThrowable(() -> tryLockingListing(connection, listing.id()));
                assertThat(failure).isInstanceOf(SQLException.class);
                assertThat(((SQLException) failure).getSQLState()).isEqualTo("55P03");
              }
              return postLockTime.toInstant();
            })
        .when(clock)
        .instant();
    var command = new ReserveListing.Command(listing.id(), randomUUID());

    // when
    var actual = underTest.execute(command);

    // then
    assertThat(actual.reservation().reservedAt()).isEqualTo(postLockTime);
    assertThat(actual.reservation().expiresAt()).isEqualTo(postLockTime.plusSeconds(900));
    assertThat(reservations.findActiveBy(listing.id())).contains(actual.reservation());
    assertThat(listings.findBy(listing.id()).orElseThrow().version()).isEqualTo(4);
    assertThat(dsl.fetchCount(OUTBOX)).isEqualTo(2);
  }

  @Test
  void should_RecheckClockAfterBatchLocks_When_ExpiringReservations() {
    // given
    var listing = listing(randomUUID()).reserve(NOW.minusSeconds(1800));
    var reservation = reservation(listing.id(), NOW);
    listings.insert(listing);
    reservations.insert(reservation);
    var reads = new AtomicInteger();
    var postLockTime = NOW.plusSeconds(2);
    doAnswer(
            invocation -> {
              if (reads.getAndIncrement() == 0) {
                return NOW.toInstant();
              }
              try (var connection = connection(true)) {
                var failure = catchThrowable(() -> tryLockingListing(connection, listing.id()));
                assertThat(failure).isInstanceOf(SQLException.class);
                assertThat(((SQLException) failure).getSQLState()).isEqualTo("55P03");
              }
              return postLockTime.toInstant();
            })
        .when(clock)
        .instant();

    // when
    var actual = expireReservations.execute(new ExpireReservations.Command(10));

    // then
    assertThat(actual.processed()).isEqualTo(1);
    assertThat(reads.get()).isEqualTo(2);
    assertThat(listings.findBy(listing.id()).orElseThrow().updatedAt()).isEqualTo(postLockTime);
    assertThat(reservations.findActiveBy(listing.id())).isEmpty();
    assertThat(dsl.fetchCount(OUTBOX)).isEqualTo(1);
  }

  @Test
  void should_CommitExpiryBeforeReportingConflict_When_CompletionReachesExpiry() {
    // given
    var listing = listing(randomUUID()).reserve(NOW.minusSeconds(1800));
    var reservation = reservation(listing.id(), NOW);
    listings.insert(listing);
    reservations.insert(reservation);
    var command = new CompleteSale.Command(reservation.id(), listing.id());

    // when
    var actual = catchThrowable(() -> completeSale.execute(command));

    // then
    assertThat(actual).isInstanceOf(ConflictException.class);
    assertThat(listings.findBy(listing.id()).orElseThrow().status())
        .isEqualTo(ListingStatus.AVAILABLE);
    assertThat(reservations.findActiveBy(listing.id())).isEmpty();
    assertThat(dsl.fetchCount(OUTBOX)).isEqualTo(1);
  }

  @TestConfiguration(proxyBeanMethods = false)
  @ComponentScan(basePackageClasses = CreateListing.class)
  static final class FlowConfiguration {}
}
