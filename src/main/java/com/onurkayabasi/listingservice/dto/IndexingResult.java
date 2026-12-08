package com.onurkayabasi.listingservice.dto;

/** Successful outcome of one versioned index attempt; failures are reported through exceptions. */
public sealed interface IndexingResult {
  /** The document was stored at the supplied listing version. */
  record Applied() implements IndexingResult {}

  /** The stored listing version is verified to be equal to or newer than the supplied version. */
  record DuplicateOrOlder() implements IndexingResult {}
}
