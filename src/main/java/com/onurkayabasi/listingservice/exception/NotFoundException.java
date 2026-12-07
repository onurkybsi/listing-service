package com.onurkayabasi.listingservice.exception;

public final class NotFoundException extends RuntimeException {
  public NotFoundException(String message) {
    super(message);
  }
}
