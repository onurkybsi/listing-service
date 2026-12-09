package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithPostgresql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@WithPostgresql
@Import({
  TransactionalExecutorSpringImpl.class,
  ListingRepositoryJooqImpl.class,
  OutboxRepositoryJooqImpl.class
})
final class TransactionalExecutorSpringImplIntegrationTest {
  @Autowired private ListingRepository listings;
  @Autowired private OutboxRepository outbox;
  @Autowired private PostgresqlTestSupport postgres;
  @Autowired private TransactionalExecutor underTest;

  @BeforeEach
  void clearDatabase() {
    postgres.clearDatabase();
  }

  @Test
  void should_Commit_When_WorkSucceeds() throws Exception {
    // given
    var listing = listing(randomUUID());
    var entry = ListingChangedEvent.from(randomUUID(), listing).toOutboxEntry();

    // when
    var actual =
        underTest.execute(() -> {
          listings.insert(listing);
          outbox.insert(entry);
          return listing;
        });

    // then
    assertThat(actual).isEqualTo(listing);
    try (var connection = postgres.connection(true);
        var statement = connection.createStatement();
        var rows =
            statement.executeQuery(
                "SELECT (SELECT count(*) FROM listings), (SELECT count(*) FROM outbox)")) {
      assertThat(rows.next()).isTrue();
      assertThat(rows.getInt(1)).isEqualTo(1);
      assertThat(rows.getInt(2)).isEqualTo(1);
    }
  }

  @Test
  void should_Commit_When_WorkReturnsNull() {
    // given
    var listing = listing(randomUUID());

    // when
    Object actual =
        underTest.execute(() -> {
          listings.insert(listing);
          return null;
        });

    // then
    assertThat(actual).isNull();
    assertThat(listings.findBy(listing.id())).contains(listing);
  }

  @Test
  void should_RejectNestedBoundaryAndRollback_When_WorkStartsAnotherTransaction() {
    // given
    var listing = listing(randomUUID());

    // when
    var actual =
        catchThrowable(() ->
            underTest.execute(() -> {
              listings.insert(listing);
              return underTest.execute(() -> listing);
            }));

    // then
    assertThat(actual).isInstanceOf(IllegalStateException.class);
    assertThat(listings.findBy(listing.id())).isEmpty();
  }

  @Test
  void should_RollbackAndPropagateSameFailure_When_WorkThrowsError() {
    // given
    var listing = listing(randomUUID());
    var failure = new AssertionError("failed work");

    // when
    var actual =
        catchThrowable(() ->
            underTest.execute(() -> {
              listings.insert(listing);
              throw failure;
            }));

    // then
    assertThat(actual).isSameAs(failure);
    assertThat(listings.findBy(listing.id())).isEmpty();
  }
}
