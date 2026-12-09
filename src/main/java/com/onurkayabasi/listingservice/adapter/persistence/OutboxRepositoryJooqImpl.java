package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Outbox.OUTBOX;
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
    dsl.insertInto(OUTBOX)
        .set(OUTBOX.ID, entry.id())
        .set(OUTBOX.CREATED_AT, entry.createdAt().atOffset(UTC))
        .set(OUTBOX.AGGREGATE_ID, entry.aggregateId())
        .set(OUTBOX.AGGREGATE_TYPE, entry.aggregateType())
        .set(OUTBOX.EVENT_TYPE, entry.eventType())
        .set(OUTBOX.PAYLOAD, jsonb(jsonMapper.writeValueAsString(entry.payload())))
        .execute();
  }
}
