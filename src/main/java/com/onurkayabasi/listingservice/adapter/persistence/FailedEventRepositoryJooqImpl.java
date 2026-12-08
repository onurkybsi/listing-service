package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.FailedEvent.FAILED_EVENT;
import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.jooq.JSONB.jsonb;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.port.FailedEventRepository;
import java.time.Clock;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Appends failures using the caller's transaction; uncertain retries may append another record. */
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
    dsl.insertInto(FAILED_EVENT)
        .set(FAILED_EVENT.ID, randomUUID())
        .set(FAILED_EVENT.CREATED_AT, clock.instant().atOffset(UTC))
        .set(FAILED_EVENT.ORIGINAL_TOPIC, event.originalTopic())
        .set(FAILED_EVENT.PAYLOAD, jsonb(jsonMapper.writeValueAsString(event.event())))
        .set(FAILED_EVENT.ERROR, event.error())
        .execute();
  }
}
