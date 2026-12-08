package com.onurkayabasi.listingservice.exception;

/** A business conflict that must be resolved before retrying the operation. */
public final class ConflictException extends PermanentException {
  public ConflictException(String message) {
    super(message);
  }
}
