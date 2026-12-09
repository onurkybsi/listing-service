package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Retrieves autocomplete or fuzzy matches, logging incomplete execution before returning matches.
 */
public final class SearchListings {
  private static final Logger LOGGER = LoggerFactory.getLogger(SearchListings.class);

  private final ListingSearchRepository listingSearchRepository;

  SearchListings(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  public Result execute(Command command) {
    var result =
        switch (command.type()) {
          case AUTOCOMPLETE ->
              listingSearchRepository.autocompleteSearch(command.query(), command.limit());
          case FUZZY -> listingSearchRepository.fuzzySearch(command.query(), command.limit());
        };
    if (result.incomplete()) {
      LOGGER.warn(
          "Incomplete listing search: type={}, returnedListings={}",
          command.type(),
          result.listings().size());
    }
    return new Result(result.listings());
  }

  /** Validated, stripped query; limit is 1–10 for autocomplete or 1–100 for fuzzy search. */
  public record Command(String query, int limit, Type type) {}

  /** Matching snapshots in adapter order, including available matches from partial responses. */
  public record Result(List<ListingSearchProjection> listings) {}

  public enum Type {
    AUTOCOMPLETE,
    FUZZY
  }
}
