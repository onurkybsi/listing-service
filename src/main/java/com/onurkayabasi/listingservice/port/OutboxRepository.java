package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;

public interface OutboxRepository {
  void insert(ListingChangedEvent event);
}
