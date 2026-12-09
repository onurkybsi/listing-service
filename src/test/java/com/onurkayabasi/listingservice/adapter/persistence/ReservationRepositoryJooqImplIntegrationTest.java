package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static com.onurkayabasi.listingservice.fixture.Fixtures.reservation;
import static com.onurkayabasi.listingservice.support.PostgresqlTestSupport.tryLockingListing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.dto.ExpiringReservation;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithPostgresql;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@WithPostgresql
@Import({ReservationRepositoryJooqImpl.class, ListingRepositoryJooqImpl.class})
final class ReservationRepositoryJooqImplIntegrationTest {
  @Autowired private ListingRepository listingRepository;
  @Autowired private PostgresqlTestSupport postgres;
  @Autowired private ReservationRepositoryJooqImpl underTest;

  @BeforeEach
  void clearDatabase() {
    postgres.clearDatabase();
  }

  @Nested
  final class Insert {
    @Test
    void should_PersistCompleteReservation_When_ReservationIsInserted() {
      // given
      var listing = listing(randomUUID()).reserve(NOW);
      listingRepository.insert(listing);
      var reservation = reservation(listing.id(), NOW.plusSeconds(900));

      // when
      underTest.insert(reservation);

      // then
      var actual =
          postgres
              .transactionTemplate()
              .execute(_ -> {
                listingRepository.findByForUpdate(listing.id());
                return underTest.findActiveBy(listing.id());
              });
      var expected = Optional.of(reservation);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_RejectSecondActiveReservation_When_ListingAlreadyHasOne() {
      // given
      var listing = listing(randomUUID()).reserve(NOW);
      listingRepository.insert(listing);
      underTest.insert(reservation(listing.id(), NOW.plusSeconds(900)));

      // when
      var actual =
          catchThrowable(() -> underTest.insert(reservation(listing.id(), NOW.plusSeconds(900))));

      // then
      assertThat(actual).isInstanceOf(DataIntegrityViolationException.class);
    }
  }

  @Nested
  final class Update {
    @Test
    void should_CloseReservationWithoutChangingOriginalTimes_When_ReservationExists() {
      // given
      var listing = listing(randomUUID()).reserve(NOW);
      listingRepository.insert(listing);
      var original = reservation(listing.id(), NOW.plusSeconds(900));
      underTest.insert(original);
      var changed = original.cancel(NOW);

      // when
      underTest.update(changed);

      // then
      var actual =
          postgres
              .dslContext()
              .selectFrom(RESERVATIONS)
              .where(RESERVATIONS.ID.eq(original.id()))
              .fetchSingle(RecordMapper::toReservation);
      var expected = changed;
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_RejectUpdate_When_ReservationDoesNotExist() {
      // given
      var reservation = reservation(randomUUID(), NOW.plusSeconds(900));

      // when
      var actual = catchThrowable(() -> underTest.update(reservation));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
    }
  }

  @Nested
  final class FindActiveBy {
    @Test
    void should_ReturnExpiredActiveReservation_When_CleanupIsPending() {
      // given
      var listing = listing(randomUUID()).reserve(NOW);
      listingRepository.insert(listing);
      var reservation = reservation(listing.id(), NOW.minusSeconds(1));
      underTest.insert(reservation);
      underTest.insert(reservation(listing.id(), NOW.minusSeconds(2)).cancel(NOW));

      // when
      var actual =
          postgres
              .transactionTemplate()
              .execute(_ -> {
                listingRepository.findByForUpdate(listing.id());
                return underTest.findActiveBy(listing.id());
              });

      // then
      var expected = Optional.of(reservation);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_ReturnEmpty_When_OnlyClosedReservationsExist() {
      // given
      var listing = listing(randomUUID());
      listingRepository.insert(listing);
      underTest.insert(reservation(listing.id(), NOW.minusSeconds(1)).expire(NOW));

      // when
      var actual =
          postgres
              .transactionTemplate()
              .execute(_ -> {
                listingRepository.findByForUpdate(listing.id());
                return underTest.findActiveBy(listing.id());
              });

      // then
      assertThat(actual).isEmpty();
    }
  }

  @Nested
  final class FindExpiredForUpdateSkipLocked {
    @Test
    void should_ReturnExpiringReservationsInExpiryAndIdOrder() {
      // given
      var first =
          insertExpiringReservation(
              UUID.fromString("00000000-0000-0000-0000-000000000001"), NOW.minusSeconds(1));
      var second =
          insertExpiringReservation(UUID.fromString("00000000-0000-0000-0000-000000000002"), NOW);
      insertExpiringReservation(UUID.fromString("00000000-0000-0000-0000-000000000003"), NOW);
      insertExpiringReservation(randomUUID(), NOW.plusSeconds(1));
      listingRepository.insert(listing(randomUUID()));

      // when
      var actual = underTest.findExpiredForUpdateSkipLocked(NOW, 2);

      // then
      var expected = List.of(first, second);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_SkipLockedListingAndRetainClaimLock_When_AnotherTransactionHoldsFirstListing()
        throws Exception {
      // given
      var first = insertExpiringReservation(randomUUID(), NOW.minusSeconds(2));
      var second = insertExpiringReservation(randomUUID(), NOW.minusSeconds(1));
      try (var competing = postgres.connection(false);
          var observer = postgres.connection(false)) {
        tryLockingListing(competing, first.listing().id());

        // when
        var actual =
            postgres
                .transactionTemplate()
                .execute(_ -> {
                  postgres.dslContext().execute("SET LOCAL lock_timeout = '1s'");
                  var claimed = underTest.findExpiredForUpdateSkipLocked(NOW, 2);
                  var failure =
                      catchThrowable(() -> tryLockingListing(observer, second.listing().id()));
                  assertThat(failure)
                      .isInstanceOfSatisfying(
                          SQLException.class,
                          exception -> assertThat(exception.getSQLState()).isEqualTo("55P03"));
                  return claimed;
                });

        // then
        var expected = List.of(second);
        assertThat(actual).isEqualTo(expected);
        competing.rollback();
        observer.rollback();
        tryLockingListing(observer, second.listing().id());
        observer.rollback();
      }
    }

    @ParameterizedTest
    @EnumSource(
        value = ListingStatus.class,
        names = {"AVAILABLE", "SOLD"})
    void should_ExcludeNonReservedListings_When_ActiveReservationHasExpired(ListingStatus status) {
      // given
      var listing = listing(randomUUID());
      if (status == ListingStatus.SOLD) {
        listing = listing.reserve(NOW).sell(NOW);
      }
      listingRepository.insert(listing);
      underTest.insert(reservation(listing.id(), NOW.minusSeconds(1)));

      // when
      var actual = underTest.findExpiredForUpdateSkipLocked(NOW, 10);

      // then
      assertThat(actual).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void should_ExcludeClosedReservations_When_TheirExpiryHasPassed(ReservationStatus status) {
      // given
      var listing = listing(randomUUID()).reserve(NOW);
      listingRepository.insert(listing);
      var closed = reservation(listing.id(), NOW.minusSeconds(1));
      underTest.insert(closed);
      postgres
          .dslContext()
          .update(RESERVATIONS)
          .set(
              RESERVATIONS.STATUS,
              com.onurkayabasi.listingservice.adapter.persistence.jooq.enums.ReservationStatus
                  .valueOf(status.name()))
          .where(RESERVATIONS.ID.eq(closed.id()))
          .execute();
      underTest.insert(reservation(listing.id(), NOW.plusSeconds(900)));

      // when
      var actual =
          postgres
              .transactionTemplate()
              .execute(_ -> underTest.findExpiredForUpdateSkipLocked(NOW, 10));

      // then
      assertThat(actual).isEmpty();
    }

    @Test
    void should_ReturnEmpty_When_NoActiveReservationHasExpired() {
      // given
      insertExpiringReservation(randomUUID(), NOW.plusSeconds(1));

      // when
      var actual =
          postgres
              .transactionTemplate()
              .execute(_ -> underTest.findExpiredForUpdateSkipLocked(NOW, 10));

      // then
      assertThat(actual).isEmpty();
    }
  }

  private ExpiringReservation insertExpiringReservation(UUID listingId, OffsetDateTime expiresAt) {
    var listing = listing(listingId).reserve(NOW);
    var reservation = reservation(listingId, expiresAt);
    listingRepository.insert(listing);
    underTest.insert(reservation);
    return new ExpiringReservation(listing, reservation);
  }
}
