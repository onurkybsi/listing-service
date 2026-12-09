package com.onurkayabasi.listingservice.exception;

public final class ConflictException extends PermanentException {
  public ConflictException(String message) {
    super(message);
  }
}
