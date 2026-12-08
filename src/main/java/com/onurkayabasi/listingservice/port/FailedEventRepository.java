package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.dto.FailedEvent;

/** Append-only storage for failed events, preserving their original contract topics. */
public interface FailedEventRepository {
  /**
   * Appends in the caller's transaction or throws. The caller owns commit and rollback; repeated
   * inserts after uncertain outcomes may append separate failure records for the same event.
   */
  <T> void insert(FailedEvent<T> event);
}
