package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.dto.IndexingResult;
import com.onurkayabasi.listingservice.dto.ListingSearchResult;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;

/** The index is eventually consistent. */
public interface ListingSearchRepository {
  /**
   * Atomically creates the document or replaces it only with a strictly newer listing version.
   *
   * @return applied, or duplicate/older after verifying an equal or newer stored version
   * @throws RetryableException for temporary failures, including uncertain timeout outcomes
   * @throws PermanentException for failures requiring correction
   */
  IndexingResult apply(ListingSearchProjection listing, long version);

  /**
   * Returns up to {@code limit} AVAILABLE listings matching title prefixes.
   *
   * @param query stripped, nonblank query of at most 200 characters
   * @param limit 1–10
   */
  ListingSearchResult autocompleteSearch(String query, int limit);

  /**
   * Returns up to {@code limit} AVAILABLE title/description matches in relevance order, with
   * bounded typo tolerance.
   *
   * @param query stripped, nonblank query of at most 200 characters
   * @param limit 1–100
   */
  ListingSearchResult fuzzySearch(String query, int limit);
}
