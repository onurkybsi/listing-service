package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.ListingSearchProjection;
import java.util.List;

/** Queries the eventually consistent search index without reading authoritative listing state. */
public interface ListingSearchRepository {
  /**
   * Returns at most {@code limit} listings whose indexed status is AVAILABLE and whose titles match
   * {@code query} as a prefix query, without typo correction. Descriptions are not searched.
   * Results may be stale; reservation flows must check authoritative availability.
   *
   * @param query validated, stripped, nonblank query of at most 200 characters
   * @param limit validated result limit from 1 through 10
   */
  List<ListingSearchProjection> autocomplete(String query, int limit);
}
