package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import java.util.List;

/**
 * Queries and writes an eventually consistent listing index. Reservations must verify authoritative
 * availability.
 */
public interface ListingSearchRepository {
  /**
   * Atomically creates the document or replaces it only with a strictly newer listing version.
   * Retains unavailable snapshots to prevent stale events from restoring availability.
   *
   * @return applied, or duplicate/older only when an equal or newer stored version is verified
   * @throws RuntimeException if indexing fails, including when a timeout leaves the write uncertain
   */
  IndexingResult apply(ListingSearchProjection listing, long version);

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
