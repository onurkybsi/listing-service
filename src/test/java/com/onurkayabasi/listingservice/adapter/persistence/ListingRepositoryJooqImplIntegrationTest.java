package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import java.util.Currency;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

@Import(ListingRepositoryJooqImpl.class)
final class ListingRepositoryJooqImplIntegrationTest extends PostgresqlIntegrationTest {
  @Autowired private ListingRepositoryJooqImpl underTest;

  @Nested
  final class Insert {
    @Test
    void should_PersistListing() {
      // given
      var listing = listing(randomUUID());

      // when
      underTest.insert(listing);

      // then
      var actual = underTest.findBy(listing.id());
      var expected = Optional.of(listing);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_PropagateConstraintFailure_When_IdentityAlreadyExists() {
      // given
      var listing = listing(randomUUID());
      underTest.insert(listing);

      // when
      var actual = catchThrowable(() -> underTest.insert(listing));

      // then
      assertThat(actual).isInstanceOf(DataIntegrityViolationException.class);
    }
  }

  @Nested
  final class FindBy {
    @Test
    void should_ReturnListingById() {
      // given
      var listing = listing(randomUUID()).reserve(NOW).sell(NOW);
      underTest.insert(listing);

      // when
      var actual = underTest.findBy(listing.id());

      // then
      var expected = Optional.of(listing);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_ReturnEmpty_When_ListingDoesNotExist() {
      // given
      var id = randomUUID();

      // when
      var actual = underTest.findBy(id);

      // then
      assertThat(actual).isEmpty();
    }
  }

  @Nested
  final class FindByForUpdate {
    @Test
    void should_HoldListingLockUntilCommit_When_ListingExists() throws Exception {
      // given
      var listing = listing(randomUUID());
      underTest.insert(listing);
      try (var competing = connection(false)) {
        // when
        var actual =
            new TransactionTemplate(transactionManager)
                .execute(status -> {
                  var found = underTest.findByForUpdate(listing.id());
                  var failure = catchThrowable(() -> tryLockingListing(competing, listing.id()));
                  assertThat(failure).hasMessageContaining("could not obtain lock");
                  return found;
                });

        // then
        var expected = Optional.of(listing);
        assertThat(actual).isEqualTo(expected);
        competing.rollback();
        tryLockingListing(competing, listing.id()); // Succeeds to acquire this time.
        competing.rollback();
      }
    }

    @Test
    void should_ReturnEmpty_When_LockedListingDoesNotExist() {
      // given
      var id = randomUUID();

      // when
      var actual =
          new TransactionTemplate(transactionManager)
              .execute(status -> underTest.findByForUpdate(id));

      // then
      assertThat(actual).isEmpty();
    }
  }

  @Nested
  final class Update {
    @Test
    void should_UpdateEditableFields_When_ListingExists() {
      // given
      var original = listing(randomUUID());
      underTest.insert(original);
      var changed =
          new Listing(
              original.id(),
              original.createdAt(),
              NOW.plusSeconds(1),
              original.sellerId(),
              "Updated title",
              "Updated description",
              250,
              Currency.getInstance("JPY"),
              ListingStatus.RESERVED,
              2);

      // when
      underTest.update(changed);

      // then
      var actual = underTest.findBy(original.id());
      var expected = Optional.of(changed);
      assertThat(actual).isEqualTo(expected);
    }

    @Test
    void should_RejectUpdate_When_ListingDoesNotExist() {
      // given
      var listing = listing(randomUUID());

      // when
      var actual = catchThrowable(() -> underTest.update(listing));

      // then
      assertThat(actual).isInstanceOf(IllegalStateException.class);
    }
  }
}
