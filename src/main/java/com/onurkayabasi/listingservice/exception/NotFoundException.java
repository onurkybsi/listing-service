package com.onurkayabasi.listingservice.exception;

/** A missing resource that prevents the requested operation from completing. */
public final class NotFoundException extends PermanentException {
  public NotFoundException(String message) {
    super(message);
  }
}
