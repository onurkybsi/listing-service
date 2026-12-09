package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import java.util.List;

/**
 * Available indexed matches in relevance order. Incomplete results may omit matches or have partial
 * ranking after timeouts or shard failures.
 */
public record ListingSearchResult(List<ListingSearchProjection> listings, boolean incomplete) {}
