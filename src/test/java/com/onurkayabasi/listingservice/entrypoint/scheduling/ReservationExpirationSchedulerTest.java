package com.onurkayabasi.listingservice.entrypoint.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.onurkayabasi.listingservice.usecase.ExpireReservations;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
final class ReservationExpirationSchedulerTest {
  @Mock private ExpireReservations expireReservations;
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
  private @Nullable Level originalLevel;
  @Mock private ExpirationProperties properties;
  @InjectMocks private ReservationExpirationScheduler underTest;

  @BeforeEach
  void setUp() {
    var logger = (Logger) LoggerFactory.getLogger(ReservationExpirationScheduler.class);
    originalLevel = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    logs.start();
    logger.addAppender(logs);
    when(properties.batchSize()).thenReturn(100);
  }

  @AfterEach
  void cleanUp() {
    var logger = (Logger) LoggerFactory.getLogger(ReservationExpirationScheduler.class);
    logger.detachAppender(logs);
    logger.setLevel(originalLevel); // So other tests keep using the original level.
    logs.stop();
  }

  @ParameterizedTest
  @ValueSource(ints = {7, 0})
  void should_ProcessOneBoundedBatchAndLogProgress(int processed) {
    // given
    when(expireReservations.execute(any())).thenReturn(new ExpireReservations.Result(processed));

    // when
    underTest.execute();

    // then
    var expected = new ExpireReservations.Command(100);
    verify(expireReservations).execute(expected);
    assertThat(logs.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .containsExactly(
            "Reservation expiration started: limit=100",
            "Reservation expiration completed: processed=" + processed);
    assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsOnly(Level.DEBUG);
  }

  @Test
  void should_WarnOfPossibleBacklog_When_BatchReachesLimit() {
    // given
    when(expireReservations.execute(any())).thenReturn(new ExpireReservations.Result(100));

    // when
    underTest.execute();

    // then
    var expected = new ExpireReservations.Command(100);
    verify(expireReservations).execute(expected);
    assertThat(logs.list)
        .filteredOn(event -> event.getLevel() == Level.WARN)
        .extracting(ILoggingEvent::getFormattedMessage)
        .containsExactly("Reservation expiration batch full: limit=100");
  }

  @Test
  void should_LogFailureWithDiagnostic_When_BatchFails() {
    // given
    var failure = new IllegalStateException("database unavailable");
    when(expireReservations.execute(any())).thenThrow(failure);

    // when
    underTest.execute();

    // then
    var expected = new ExpireReservations.Command(100);
    verify(expireReservations).execute(expected);
    assertThat(logs.list)
        .filteredOn(event -> event.getLevel() == Level.ERROR)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getFormattedMessage()).isEqualTo("Reservation expiration failed");
          assertThat(event.getThrowableProxy().getMessage()).isEqualTo(failure.getMessage());
        });
    assertThat(logs.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .noneMatch(message -> message.startsWith("Reservation expiration completed"));
  }
}
