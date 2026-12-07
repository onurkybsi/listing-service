package com.onurkayabasi.domain;

import java.util.Currency;
import java.util.UUID;

/**
 * Complete search data, including unavailable states so old availability can be replaced.
 *
 * @param price amount in the minor unit of {@code currency}, for example cents for EUR or yen for
 *     JPY
 */
public record ListingSearchProjection(
        UUID id,
        String title,
        String description,
        long price,
        Currency currency,
        ListingStatus status) {
    /**
     * Copies search data from a listing without changing its price or currency.
     *
     * @return full search projection retaining the listing's identity and availability
     */
    public static ListingSearchProjection from(Listing listing) {
        return new ListingSearchProjection(
                listing.id(),
                listing.title(),
                listing.description(),
                listing.price(),
                listing.currency(),
                listing.status());
    }
}
