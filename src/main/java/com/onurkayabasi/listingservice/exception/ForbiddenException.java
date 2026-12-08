package com.onurkayabasi.listingservice.exception;

/** An authorization failure requiring correction before retrying the operation. */
public final class ForbiddenException extends PermanentException {
  public ForbiddenException(String message) {
    super(message);
  }
}
