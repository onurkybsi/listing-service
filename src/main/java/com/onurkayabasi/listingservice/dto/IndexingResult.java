package com.onurkayabasi.listingservice.dto;

public sealed interface IndexingResult {
  record Applied() implements IndexingResult {}

  /** Stored version is the same or newer. */
  record DuplicateOrOlder() implements IndexingResult {}
}
