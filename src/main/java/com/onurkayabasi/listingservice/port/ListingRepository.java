package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.Listing;
import java.util.Optional;
import java.util.UUID;

public interface ListingRepository {
  void insert(Listing listing);

  Optional<Listing> findBy(UUID id);

  /** Locks the listing in the caller's transaction until commit or rollback. */
  Optional<Listing> findByForUpdate(UUID id);

  void update(Listing listing);

  /**
   * Updates the listing only if its expected version matches; returns false when no row matches.
   */
  boolean update(Listing listing, long expectedVersion);
}
