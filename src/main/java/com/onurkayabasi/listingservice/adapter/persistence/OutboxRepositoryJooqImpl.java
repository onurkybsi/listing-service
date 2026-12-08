package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.OutboxEvent.OUTBOX_EVENT;
import static java.time.ZoneOffset.UTC;
import static org.jooq.JSONB.jsonb;

import com.onurkayabasi.listingservice.dto.OutboxEntry;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
final class OutboxRepositoryJooqImpl implements OutboxRepository {
  private final DSLContext dsl;
  private final JsonMapper jsonMapper;

  OutboxRepositoryJooqImpl(DSLContext dsl, JsonMapper jsonMapper) {
    this.dsl = dsl;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public <T> void insert(OutboxEntry<T> entry) {
    dsl.insertInto(OUTBOX_EVENT)
        .set(OUTBOX_EVENT.ID, entry.id())
        .set(OUTBOX_EVENT.CREATED_AT, entry.createdAt().atOffset(UTC))
        .set(OUTBOX_EVENT.AGGREGATE_ID, entry.aggregateId())
        .set(OUTBOX_EVENT.AGGREGATE_TYPE, entry.aggregateType())
        .set(OUTBOX_EVENT.EVENT_TYPE, entry.eventType())
        .set(OUTBOX_EVENT.PAYLOAD, jsonb(jsonMapper.writeValueAsString(entry.payload())))
        .execute();
  }
}
