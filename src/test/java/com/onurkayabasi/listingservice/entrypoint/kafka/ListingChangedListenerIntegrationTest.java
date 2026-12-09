package com.onurkayabasi.listingservice.entrypoint.kafka;

import static com.onurkayabasi.listingservice.fixture.Fixtures.listing;
import static java.util.UUID.randomUUID;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.usecase.IndexListingChangedEvent;
import com.onurkayabasi.listingservice.usecase.RecordFailedEvent;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@Import({KafkaConfiguration.class, ListingChangedListener.class})
@TestPropertySource(
    properties = {
      "spring.kafka.consumer.group-id=listing-service-test",
      "kafka.retry-delay-ms=10",
      "kafka.max-retries=2"
    })
@EmbeddedKafka(partitions = 1, topics = "listing-changed.v1")
final class ListingChangedListenerIntegrationTest extends KafkaIntegrationTest {
  @MockitoBean private IndexListingChangedEvent useCase;
  @MockitoBean private RecordFailedEvent<Object> recordFailure;
  private MessageListenerContainer underTest;

  @BeforeEach
  void setUp() {
    underTest = registry.getListenerContainer("listing-changed-listener");
    underTest.start();
    ContainerTestUtils.waitForAssignment(underTest, 1);
  }

  @AfterEach
  void cleanUp() {
    underTest.stop();
  }

  @Test
  void should_ForwardEventToUseCase() throws Exception {
    // given
    var event = event();
    when(useCase.execute(any())).thenReturn(new IndexingResult.Applied());

    // when
    send(event);

    // then
    var expected = new IndexListingChangedEvent.Command(event);
    verify(useCase, timeout(5000)).execute(expected);
  }

  @Test
  void should_RetryAsConfigured_When_RetryableExceptionIsThrown() throws Exception {
    // given
    var event = event();
    var failure = new RetryableException("temporary failure");
    when(useCase.execute(any()))
        .thenThrow(failure, failure)
        .thenReturn(new IndexingResult.Applied());

    // when
    send(event);

    // then
    var expected = new IndexListingChangedEvent.Command(event);
    verify(useCase, timeout(5000).times(3)).execute(expected);
  }

  @Test
  void should_RecordFailure_When_RetriesAreExhausted() throws Exception {
    // given
    var event = event();
    var failure = new RetryableException("persistent failure");
    when(useCase.execute(any())).thenThrow(failure);

    // when
    send(event);

    // then
    var expected = new RecordFailedEvent.Command<Object>(event, "listing-changed.v1", failure);
    verify(recordFailure, timeout(5000)).execute(expected);
    verify(useCase, times(3)).execute(new IndexListingChangedEvent.Command(event));
  }

  @ParameterizedTest
  @MethodSource("nonRetryableFailures")
  void should_RecordFailureDirectly_When_ExceptionIsNotRetryable(RuntimeException failure)
      throws Exception {
    // given
    var event = event();
    when(useCase.execute(any())).thenThrow(failure);

    // when
    send(event);

    // then
    var expected = new RecordFailedEvent.Command<Object>(event, "listing-changed.v1", failure);
    verify(recordFailure, timeout(5000)).execute(expected);
    verify(useCase).execute(new IndexListingChangedEvent.Command(event));
  }

  private void send(ListingChangedEvent event) throws Exception {
    send("listing-changed.v1", event.payload().id().toString(), event);
  }

  private static ListingChangedEvent event() {
    return ListingChangedEvent.from(randomUUID(), listing(randomUUID()));
  }

  private static Stream<RuntimeException> nonRetryableFailures() {
    return Stream.of(
        new PermanentException("permanent failure"),
        new IllegalStateException("unexpected failure"));
  }
}
