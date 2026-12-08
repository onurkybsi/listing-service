package com.onurkayabasi.listingservice;

import static org.springframework.boot.SpringApplication.run;

import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(proxyBeanMethods = false)
final class ListingServiceApplication {
  public static void main(String[] args) {
    run(ListingServiceApplication.class, args);
  }
}
