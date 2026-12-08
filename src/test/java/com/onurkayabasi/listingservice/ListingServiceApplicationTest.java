package com.onurkayabasi.listingservice;

import static java.time.Clock.systemUTC;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootTest
final class ListingServiceApplicationTest {
  @Test
  void should_StartApplication_When_ExternalServicesAreAbsent(
      @Autowired ConfigurableApplicationContext context) {
    // given
    // The application uses its default configuration without external service adapters.

    // when
    var actual = context.isActive();

    // then
    var expected = systemUTC();
    assertThat(actual).isTrue();
    assertThat(context.getBean(Clock.class)).isEqualTo(expected);
  }
}
