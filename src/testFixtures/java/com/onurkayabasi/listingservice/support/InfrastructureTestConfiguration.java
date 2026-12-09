package com.onurkayabasi.listingservice.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.Network;

@TestConfiguration(proxyBeanMethods = false)
final class InfrastructureTestConfiguration {
  private InfrastructureTestConfiguration() {}

  @Bean(destroyMethod = "close")
  static Network network() {
    return Network.newNetwork();
  }
}
