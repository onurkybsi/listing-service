package com.onurkayabasi.listingservice.exception;

public final class UnprocessableContentException extends PermanentException {
  public UnprocessableContentException(String message) {
    super(message);
  }

  public UnprocessableContentException(String message, Throwable cause) {
    super(message, cause);
  }
}
