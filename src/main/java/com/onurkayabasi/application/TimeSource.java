package com.onurkayabasi.application;

import java.time.Instant;

/** Authoritative time used by application flows for timestamps and expiry decisions. */
@FunctionalInterface
public interface TimeSource {
  /**
   * Reads current time inside the active {@link TransactionRunner} callback. For operations on
   * existing listings, callers must acquire the listing lock before reading time and rechecking the
   * reservation state. A time read before waiting for a lock must not be reused afterward.
   *
   * <p>The persistence adapter must read PostgreSQL's current wall-clock time on the same
   * transaction connection, rather than a timestamp frozen at transaction start. Tests can supply a
   * deterministic time source without a database.
   *
   * @return authoritative time at this read
   */
  Instant now();
}
