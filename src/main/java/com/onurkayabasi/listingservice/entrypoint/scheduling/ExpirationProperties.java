package com.onurkayabasi.listingservice.entrypoint.scheduling;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("scheduling.reservation-expiration")
@Validated
record ExpirationProperties(
    @DefaultValue("100") @Min(1) int batchSize, @DefaultValue("5000") @Min(1) long fixedDelayMs) {}
