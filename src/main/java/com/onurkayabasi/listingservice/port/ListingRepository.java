package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.Listing;

public interface ListingRepository {
  void insert(Listing listing);
}
