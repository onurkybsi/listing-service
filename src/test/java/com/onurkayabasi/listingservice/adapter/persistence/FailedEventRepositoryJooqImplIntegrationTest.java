package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.FailedEvents.FAILED_EVENTS;
import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.util.UUID.randomUUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.onurkayabasi.listingservice.dto.FailedEvent;
import com.onurkayabasi.listingservice.support.PostgresqlTestSupport;
import com.onurkayabasi.listingservice.support.WithPostgresql;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@WithPostgresql
@Import(FailedEventRepositoryJooqImpl.class)
final class FailedEventRepositoryJooqImplIntegrationTest {
  @Autowired private JsonMapper jsonMapper;
  @Autowired private PostgresqlTestSupport postgres;
  @Autowired private FailedEventRepositoryJooqImpl underTest;

  @BeforeEach
  void setUp() {
    postgres.clearDatabase();
  }

  @Test
  void should_PersistFailedEvent() {
    // given
    var event =
        Map.of(
            "id",
            randomUUID(),
            "payment",
            Map.of("reservationId", randomUUID(), "confirmedAt", NOW));
    var failure = new FailedEvent<>(event, "payment-completed.v2", "Payment diagnostic");

    // when
    underTest.insert(failure);

    // then
    var actual = postgres.dslContext().selectFrom(FAILED_EVENTS).fetchSingle();
    assertThat(actual.getId()).isNotNull();
    assertThat(actual.getCreatedAt()).isEqualTo(NOW);
    assertThat(actual.getEventType()).isEqualTo(failure.originalTopic());
    assertThat(actual.getError()).isEqualTo(failure.error());
    assertThat(jsonMapper.readTree(actual.getPayload().data()))
        .isEqualTo(jsonMapper.valueToTree(event));
  }

  @Test
  void should_PropagateFailure_When_CommitIsRejected() {
    // given
    var failure = new FailedEvent<>(Map.of("id", "event-id"), "listing-changed.v1", "diagnostic");
    postgres
        .dslContext()
        .execute(
            """
            CREATE FUNCTION reject_failure_commit() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN RAISE EXCEPTION 'T20 commit rejected'; END $$
            """);
    postgres
        .dslContext()
        .execute(
            """
            CREATE CONSTRAINT TRIGGER reject_failure_commit AFTER INSERT ON failed_events
            DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reject_failure_commit()
            """);
    try {
      // when
      var actual = catchThrowable(() -> underTest.insert(failure));

      // then
      assertThat(actual)
          .isInstanceOf(RuntimeException.class)
          .hasStackTraceContaining("T20 commit rejected");
      assertThat(postgres.dslContext().fetchCount(FAILED_EVENTS)).isZero();
    } finally {
      postgres.dslContext().execute("DROP TRIGGER reject_failure_commit ON failed_events");
      postgres.dslContext().execute("DROP FUNCTION reject_failure_commit()");
    }
  }
}
