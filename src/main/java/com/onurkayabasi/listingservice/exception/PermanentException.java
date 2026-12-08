package com.onurkayabasi.listingservice.exception;

/** Failure requiring correction before retrying; base class for permanent application failures. */
public class PermanentException extends RuntimeException {
  public PermanentException(String message) {
    super(message);
  }

  public PermanentException(String message, Throwable cause) {
    super(message, cause);
  }
}
