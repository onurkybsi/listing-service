package com.onurkayabasi.listingservice.port;

import com.onurkayabasi.listingservice.dto.OutboxEntry;

/** Appends generic outbox entries using the caller's transaction. */
public interface OutboxRepository {
  <T> void insert(OutboxEntry<T> entry);
}
