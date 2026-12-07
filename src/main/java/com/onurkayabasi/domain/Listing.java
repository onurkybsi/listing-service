package com.onurkayabasi.domain;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * Immutable listing snapshot. Input is validated at application entrypoints.
 *
 * @param version listing revision used to order changes
 * @param price amount in the minor unit of {@code currency}, for example cents for EUR or yen for
 *     JPY
 */
public record Listing(
        UUID id,
        UUID sellerId,
        Instant createdAt,
        long version,
        String title,
        String description,
        long price,
        Currency currency,
        ListingStatus status,
        Instant updatedAt) {}
