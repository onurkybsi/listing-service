package com.onurkayabasi.listingservice.entrypoint.http;

import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.usecase.SearchListings;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Separate search endpoints; non-final to support Spring's method-validation proxy. */
@RestController
@RequestMapping("/listings")
@Validated
class SearchController {
  private final SearchListings searchListings;

  SearchController(SearchListings searchListings) {
    this.searchListings = searchListings;
  }

  @GetMapping("/autocomplete")
  List<ListingSearchProjection> autocomplete(
      @RequestParam @NotBlank @Size(max = 200) String query,
      @RequestParam(defaultValue = "10") @Min(1) @Max(10) int limit) {
    return searchListings
        .execute(new SearchListings.Command(query.strip(), limit, SearchListings.Type.AUTOCOMPLETE))
        .listings();
  }

  @GetMapping("/search")
  List<ListingSearchProjection> search(
      @RequestParam @NotBlank @Size(max = 200) String query,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
    return searchListings
        .execute(new SearchListings.Command(query.strip(), limit, SearchListings.Type.FUZZY))
        .listings();
  }
}
