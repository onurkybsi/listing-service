package com.onurkayabasi.listingservice;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
import static org.assertj.core.api.Assertions.assertThat;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.OutboxRecord;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

record ListingOutboxAssertions(JsonMapper jsonMapper, PostgresqlTestSupport postgres) {
  void verifyPayload(Listing resource) {
    var actual =
        postgres
            .dslContext()
            .selectFrom(OUTBOX)
            .where(OUTBOX.AGGREGATE_ID.eq(resource.id()))
            .and("payload -> 'payload' ->> 'version' = ?", Long.toString(resource.version()))
            .fetchSingle();
    verifyOutboxEntry(actual, resource);
  }

  void verifyHistory(UUID listingId, Listing... expectedResources) {
    var actualOutboxEntries =
        postgres.dslContext().selectFrom(OUTBOX).where(OUTBOX.AGGREGATE_ID.eq(listingId)).fetch();
    assertThat(actualOutboxEntries).hasSize(expectedResources.length);
    for (var resource : expectedResources) {
      assertThat(actualOutboxEntries)
          .filteredOn(entry -> extractPayload(entry).payload().version() == resource.version())
          .singleElement()
          .satisfies(entry -> verifyOutboxEntry(entry, resource));
    }
  }

  private void verifyOutboxEntry(OutboxRecord actual, Listing expected) {
    assertThat(actual.getId()).isNotNull();
    assertThat(actual.getCreatedAt()).isEqualTo(expected.updatedAt());
    assertThat(actual.getAggregateId()).isEqualTo(expected.id());
    assertThat(actual.getAggregateType()).isEqualTo(Listing.class.getSimpleName());
    assertThat(actual.getEventType()).isEqualTo("listing-changed.v1");
    var expectedPayload = ListingChangedEvent.from(actual.getId(), expected);
    assertThat(extractPayload(actual)).isEqualTo(expectedPayload);
  }

  private ListingChangedEvent extractPayload(OutboxRecord from) {
    return jsonMapper.readValue(from.getPayload().data(), ListingChangedEvent.class);
  }
}
