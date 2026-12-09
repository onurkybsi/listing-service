package com.onurkayabasi.listingservice.dto;

import java.time.Instant;
import java.util.UUID;

/** The payload is the complete event, not just its domain data. */
public record OutboxEntry<T>(
    UUID id,
    Instant createdAt,
    UUID aggregateId,
    String aggregateType,
    String eventType,
    T payload) {}
