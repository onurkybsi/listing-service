package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.Listing;
import java.util.Optional;
import java.util.UUID;

public interface ListingRepository {
  void insert(Listing listing);

  Optional<Listing> findBy(UUID id);
}
