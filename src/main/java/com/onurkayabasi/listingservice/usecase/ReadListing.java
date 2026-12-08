package com.onurkayabasi.listingservice.usecase;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.port.ListingRepository;
import java.util.UUID;

public final class ReadListing {
  private final ListingRepository listingRepository;

  ReadListing(ListingRepository listingRepository) {
    this.listingRepository = listingRepository;
  }

  public Result execute(Command command) {
    return listingRepository
        .findBy(command.id())
        .map(Result::new)
        .orElseThrow(() -> new NotFoundException("Listing not found: " + command.id()));
  }

  public record Command(UUID id) {}

  public record Result(Listing listing) {}
}
