package com.onurkayabasi.listingservice.exception;

/** Temporary failure safe to retry; base class for retryable application failures. */
public class RetryableException extends RuntimeException {
  public RetryableException(String message) {
    super(message);
  }

  public RetryableException(String message, Throwable cause) {
    super(message, cause);
  }
}
