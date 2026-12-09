package com.onurkayabasi.listingservice.support;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.ZoneOffset.UTC;

import java.time.Clock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
final class FixedClockTestConfiguration {
  @Bean
  static Clock clock() {
    return Clock.fixed(NOW.toInstant(), UTC);
  }
}
