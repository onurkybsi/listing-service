package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import java.util.List;

/**
 * Available indexed matches in relevance order. Incomplete results may omit matches or have
 * incomplete ranking because query execution timed out or some shards failed.
 */
public record ListingSearchResult(List<ListingSearchProjection> listings, boolean incomplete) {}
