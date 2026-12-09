package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import java.util.List;

/**
 * {@code AVAILABLE} listing matches in relevance order, with an indication of partial results.
 *
 * @param incomplete whether the search timed out or any shards failed
 */
public record ListingSearchResult(List<ListingSearchProjection> listings, boolean incomplete) {}
