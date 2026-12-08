package com.onurkayabasi.listingservice.exception;

/** Content that requires correction before the operation can succeed. */
public final class UnprocessableContentException extends PermanentException {
  public UnprocessableContentException(String message) {
    super(message);
  }

  public UnprocessableContentException(String message, Throwable cause) {
    super(message, cause);
  }
}
