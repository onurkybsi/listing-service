package com.onurkayabasi.listingservice;

import static java.time.Clock.systemUTC;
import static org.assertj.core.api.Assertions.assertThat;

import com.onurkayabasi.listingservice.port.ListingRepository;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import com.onurkayabasi.listingservice.port.OutboxRepository;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
final class ListingServiceApplicationTest {
  @MockitoBean private ListingRepository listingRepository;
  @MockitoBean private ListingSearchRepository listingSearchRepository;
  @MockitoBean private OutboxRepository outboxRepository;
  @MockitoBean private ReservationRepository reservationRepository;
  @MockitoBean private TransactionRunner transactionRunner;

  @Test
  void should_StartApplication_When_ExternalServicesAreAbsent(
      @Autowired ConfigurableApplicationContext context) {
    // given
    // Ports are mocked until persistence, transaction and search adapters are implemented.

    // when
    var actual = context.isActive();

    // then
    var expected = systemUTC();
    assertThat(actual).isTrue();
    assertThat(context.getBean(Clock.class)).isEqualTo(expected);
  }
}
