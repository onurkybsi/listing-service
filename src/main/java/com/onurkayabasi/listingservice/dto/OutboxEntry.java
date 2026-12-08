package com.onurkayabasi.listingservice.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox metadata and the complete event to serialize.
 *
 * @param payload complete event written to the outbox's JSON payload
 */
public record OutboxEntry<T>(
    UUID id,
    Instant createdAt,
    UUID aggregateId,
    String aggregateType,
    String eventType,
    T payload) {}
