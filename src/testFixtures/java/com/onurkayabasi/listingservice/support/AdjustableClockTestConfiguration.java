package com.onurkayabasi.listingservice.support;

import static com.onurkayabasi.listingservice.fixture.Fixtures.NOW;
import static java.time.ZoneOffset.UTC;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "test.clock.adjustable", havingValue = "true")
public final class AdjustableClockTestConfiguration {
  private AdjustableClockTestConfiguration() {}

  @Bean
  @Primary
  static AdjustableClock adjustableClock() {
    return new AdjustableClock(NOW.toInstant(), UTC);
  }
}
