package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.port.ListingSearchRepository;
import java.util.List;

/** Retrieves autocomplete or fuzzy matches without a database transaction. */
public final class SearchListings {
  private final ListingSearchRepository listingSearchRepository;

  SearchListings(ListingSearchRepository listingSearchRepository) {
    this.listingSearchRepository = listingSearchRepository;
  }

  public Result execute(Command command) {
    return switch (command.type()) {
      case AUTOCOMPLETE ->
          new Result(listingSearchRepository.autocompleteSearch(command.query(), command.limit()));
      case FUZZY ->
          new Result(listingSearchRepository.fuzzySearch(command.query(), command.limit()));
    };
  }

  /** Validated, stripped query; limit is 1–10 for autocomplete or 1–100 for fuzzy search. */
  public record Command(String query, int limit, Type type) {}

  /** Matching indexed snapshots in adapter order. */
  public record Result(List<ListingSearchProjection> listings) {}

  public enum Type {
    AUTOCOMPLETE,
    FUZZY
  }
}
