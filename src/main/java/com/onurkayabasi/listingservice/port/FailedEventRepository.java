package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.dto.FailedEvent;

/** Append-only storage for failed events, preserving their original contract topics. */
public interface FailedEventRepository {
  /** Persists durably or throws; repeated inserts after uncertain outcomes must be safe. */
  <T> void insert(FailedEvent<T> event);
}
