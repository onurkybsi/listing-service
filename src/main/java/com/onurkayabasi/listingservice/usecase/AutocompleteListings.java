package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.util.List;

/** Retrieves title-prefix suggestions through the search port without a database transaction. */
public final class AutocompleteListings {
  private final ListingSearchRepository listingSearchRepository;

  AutocompleteListings(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  public Result execute(Command command) {
    return new Result(listingSearchRepository.autocomplete(command.query(), command.limit()));
  }

  /** The entrypoint supplies a validated, stripped query and a result limit from 1 through 10. */
  public record Command(String query, int limit) {}

  /** Matching indexed snapshots in the order returned by the search adapter. */
  public record Result(List<ListingSearchProjection> listings) {}
}
