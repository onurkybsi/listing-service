package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.domain.ListingChangedEvent;

public interface OutboxRepository {
  void insert(ListingChangedEvent event);
}
