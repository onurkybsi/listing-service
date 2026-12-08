package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.OutboxEvent.OUTBOX_EVENT;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.port.ListingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

/** PostgreSQL integration checks for {@link OutboxRepositoryJooqImpl}. */
final class OutboxRepositoryJooqImplIntegrationTest extends PostgresIntegrationTest {
  @Autowired private JsonMapper jsonMapper;
  @Autowired private ListingRepository listingRepository;
  @Autowired private OutboxRepositoryJooqImpl underTest;

  @Test
  void should_StoreCompleteEventAndRoutingMetadata_When_EventIsAppended() {
    // given
    var listing = listing(randomUUID());
    listingRepository.insert(listing);
    var event = ListingChangedEvent.from(randomUUID(), listing);

    // when
    underTest.insert(event);

    // then
    var actual = dsl.selectFrom(OUTBOX_EVENT).fetchSingle();
    assertThat(actual.getId()).isEqualTo(event.id());
    assertThat(actual.getCreatedAt().toInstant()).isEqualTo(event.occurredAt());
    assertThat(actual.getAggregateId()).isEqualTo(listing.id());
    assertThat(actual.getAggregateType()).isEqualTo("listing");
    assertThat(actual.getAggregateVersion()).isEqualTo(listing.version());
    assertThat(actual.getEventType()).isEqualTo("listing-changed.v1");
    assertThat(jsonMapper.readValue(actual.getPayload().data(), ListingChangedEvent.class))
        .isEqualTo(event);
  }

  @Test
  void should_PropagateFailure_When_ListingDoesNotExist() {
    // given
    var event = ListingChangedEvent.from(randomUUID(), listing(randomUUID()));

    // when
    var actual = catchThrowable(() -> underTest.insert(event));

    // then
    assertThat(actual).isInstanceOf(DataIntegrityViolationException.class);
  }
}
