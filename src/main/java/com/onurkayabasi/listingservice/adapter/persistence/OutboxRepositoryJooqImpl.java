package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.OutboxEvent.OUTBOX_EVENT;
import static java.time.ZoneOffset.UTC;
import static org.jooq.JSONB.jsonb;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Appends the complete event and versioned routing contract using the caller's connection. */
@Component
final class OutboxRepositoryJooqImpl implements OutboxRepository {
  private static final String AGGREGATE_TYPE = "listing";
  private static final String EVENT_TYPE = "listing-changed.v1";

  private final DSLContext dsl;
  private final JsonMapper jsonMapper;

  OutboxRepositoryJooqImpl(DSLContext dsl, JsonMapper jsonMapper) {
    this.dsl = dsl;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void insert(ListingChangedEvent event) {
    dsl.insertInto(OUTBOX_EVENT)
        .set(OUTBOX_EVENT.ID, event.id())
        .set(OUTBOX_EVENT.CREATED_AT, event.occurredAt().atOffset(UTC))
        .set(OUTBOX_EVENT.AGGREGATE_ID, event.payload().id())
        .set(OUTBOX_EVENT.AGGREGATE_TYPE, AGGREGATE_TYPE)
        .set(OUTBOX_EVENT.AGGREGATE_VERSION, event.payload().version())
        .set(OUTBOX_EVENT.EVENT_TYPE, EVENT_TYPE)
        .set(OUTBOX_EVENT.PAYLOAD, jsonb(jsonMapper.writeValueAsString(event)))
        .execute();
  }
}
