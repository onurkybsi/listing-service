package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.FailedEvents.FAILED_EVENTS;
import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.jooq.JSONB.jsonb;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.port.FailedEventRepository;
import java.time.Clock;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
final class FailedEventRepositoryJooqImpl implements FailedEventRepository {
  private final Clock clock;
  private final DSLContext dsl;
  private final JsonMapper jsonMapper;

  FailedEventRepositoryJooqImpl(Clock clock, DSLContext dsl, JsonMapper jsonMapper) {
    this.clock = clock;
    this.dsl = dsl;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public <T> void insert(FailedEvent<T> event) {
    dsl.insertInto(FAILED_EVENTS)
        .set(FAILED_EVENTS.ID, randomUUID())
        .set(FAILED_EVENTS.CREATED_AT, clock.instant().atOffset(UTC))
        .set(FAILED_EVENTS.EVENT_TYPE, event.originalTopic())
        .set(FAILED_EVENTS.PAYLOAD, jsonb(jsonMapper.writeValueAsString(event.event())))
        .set(FAILED_EVENTS.ERROR, event.error())
        .execute();
  }
}
