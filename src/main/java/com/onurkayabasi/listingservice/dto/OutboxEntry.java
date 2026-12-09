package com.onurkayabasi.listingservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record OutboxEntry<T>(
    UUID id,
    OffsetDateTime createdAt,
    UUID aggregateId,
    String aggregateType,
    String eventType,
    T payload) {}
