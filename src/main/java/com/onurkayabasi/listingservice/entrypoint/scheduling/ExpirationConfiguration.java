package com.onurkayabasi.listingservice.entrypoint.scheduling;

import com.onurkayabasi.listingservice.usecase.ExpireReservations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = "scheduling.reservation-expiration.enabled",
    havingValue = "true",
    matchIfMissing = true)
@EnableConfigurationProperties(ExpirationProperties.class)
@EnableScheduling
final class ExpirationConfiguration {
  private ExpirationConfiguration() {}

  @Bean
  static ReservationExpirationScheduler reservationExpirationScheduler(
      ExpireReservations expireReservations, ExpirationProperties properties) {
    return new ReservationExpirationScheduler(expireReservations, properties);
  }
}
