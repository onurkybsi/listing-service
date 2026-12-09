package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.dto.OutboxEntry;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithPostgresql;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

@WithPostgresql
@Import(OutboxRepositoryJooqImpl.class)
final class OutboxRepositoryJooqImplIntegrationTest {
  @Autowired private JsonMapper jsonMapper;
  @Autowired private PostgresqlTestSupport postgres;
  @Autowired private OutboxRepositoryJooqImpl underTest;

  @BeforeEach
  void clearDatabase() {
    postgres.clearDatabase();
  }

  @Test
  void should_PersistOutboxEntry() {
    // given
    var listing = listing(randomUUID());
    var event = ListingChangedEvent.from(randomUUID(), listing);
    var entry = event.toOutboxEntry();

    // when
    underTest.insert(entry);

    // then
    var actual = postgres.dslContext().selectFrom(OUTBOX).fetchSingle();
    assertThat(actual.getId()).isEqualTo(entry.id());
    assertThat(actual.getCreatedAt()).isEqualTo(entry.createdAt());
    assertThat(actual.getAggregateId()).isEqualTo(entry.aggregateId());
    assertThat(actual.getAggregateType()).isEqualTo(entry.aggregateType());
    assertThat(actual.getEventType()).isEqualTo(entry.eventType());
    assertThat(jsonMapper.readValue(actual.getPayload().data(), ListingChangedEvent.class))
        .isEqualTo(event);
  }

  @Test
  void should_PropagateFailure() {
    // given
    var entry =
        new OutboxEntry<>(
            randomUUID(),
            NOW,
            randomUUID(),
            "listing",
            "listing-changed.v1",
            Map.of("id", "event-id"));
    underTest.insert(entry);

    // when
    var actual = catchThrowable(() -> underTest.insert(entry));

    // then
    assertThat(actual).isInstanceOf(DataIntegrityViolationException.class);
  }
}
