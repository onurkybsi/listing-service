package com.onurkayabasi.listingservice.common;

import static java.time.Clock.systemUTC;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
final class ClockConfiguration {
  private ClockConfiguration() {}

  @Bean
  static Clock clock() {
    return systemUTC();
  }
}
