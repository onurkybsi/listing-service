package com.onurkayabasi.application;

import java.time.Instant;

/** Legacy creation clock, pending migration to {@link java.time.Clock}. */
@FunctionalInterface
public interface TimeSource {
  /** Reads creation time inside the active {@link TransactionRunner} callback. */
  Instant now();
}
