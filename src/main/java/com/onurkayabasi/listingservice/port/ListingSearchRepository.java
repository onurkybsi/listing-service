package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.dto.ListingSearchResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;

/** Queries and writes an eventually consistent listing index. */
public interface ListingSearchRepository {
  /**
   * Atomically creates the document or replaces it only with a strictly newer listing version.
   *
   * @return applied, or duplicate/older only when an equal or newer stored version is verified
   * @throws RetryableException for temporary failures, including uncertain timeout outcomes
   * @throws PermanentException for failures requiring correction before retrying
   */
  IndexingResult apply(ListingSearchProjection listing, long version);

  /**
   * Returns up to {@code limit} indexed {@code AVAILABLE} listings matching title prefixes, with an
   * incomplete indicator for shard failures or query timeouts.
   *
   * @param query validated, stripped, nonblank query of at most 200 characters
   * @param limit validated result limit from 1 through 10
   */
  ListingSearchResult autocompleteSearch(String query, int limit);

  /**
   * Returns up to {@code limit} indexed {@code AVAILABLE} title/description matches in descending
   * relevance order, with an incomplete indicator for shard failures or query timeouts. The adapter
   * defines bounded typo tolerance and scoring.
   *
   * @param query validated, stripped, nonblank query of at most 200 characters
   * @param limit validated result limit from 1 through 100
   */
  ListingSearchResult fuzzySearch(String query, int limit);
}
