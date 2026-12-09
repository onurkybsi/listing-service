package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.dto.FailedEvent;

/** Append-only storage for failed events. */
public interface FailedEventRepository {
  <T> void insert(FailedEvent<T> event);
}
