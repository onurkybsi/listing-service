package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.ListingSearchProjection;
import java.util.List;

/** Queries an eventually consistent index; reservations must verify authoritative availability. */
public interface ListingSearchRepository {
  /**
   * Returns up to {@code limit} indexed {@code AVAILABLE} listings matching title prefixes, without
   * typo correction or description matching.
   *
   * @param query validated, stripped, nonblank query of at most 200 characters
   * @param limit validated result limit from 1 through 10
   */
  List<ListingSearchProjection> autocompleteSearch(String query, int limit);

  /**
   * Returns up to {@code limit} indexed {@code AVAILABLE} title/description matches in descending
   * relevance order. The adapter defines bounded typo tolerance and scoring.
   *
   * @param query validated, stripped, nonblank query of at most 200 characters
   * @param limit validated result limit from 1 through 100
   */
  List<ListingSearchProjection> fuzzySearch(String query, int limit);
}
