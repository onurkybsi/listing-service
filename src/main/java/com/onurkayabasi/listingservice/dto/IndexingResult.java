package com.onurkayabasi.listingservice.dto;

/** Indexing failures are reported through exceptions. */
public sealed interface IndexingResult {
  record Applied() implements IndexingResult {}

  /** An equal or newer stored version has been verified. */
  record DuplicateOrOlder() implements IndexingResult {}
}
