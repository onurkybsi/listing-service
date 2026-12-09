package com.onurkayabasi.listingservice.exception;

public final class NotFoundException extends PermanentException {
  public NotFoundException(String message) {
    super(message);
  }
}
