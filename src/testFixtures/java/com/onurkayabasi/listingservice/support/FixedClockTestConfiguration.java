package com.onurkayabasi.listingservice.support;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.ZoneOffset.UTC;

import java.time.Clock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
final class FixedClockTestConfiguration {
  private FixedClockTestConfiguration() {}

  @Bean
  @Primary
  static Clock fixedClock() {
    return Clock.fixed(NOW.toInstant(), UTC);
  }
}
