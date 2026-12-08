package com.onurkayabasi.listingservice.entrypoint.http;

import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.exception.UnprocessableContentException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Maps application failures and HTTP binding/validation errors to consistent problem responses. */
@RestControllerAdvice
final class GlobalExceptionHandler {
  private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private GlobalExceptionHandler() {}

  @ExceptionHandler(NotFoundException.class)
  static ProblemDetail notFound(NotFoundException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
  }

  @ExceptionHandler(ForbiddenException.class)
  static ProblemDetail forbidden(ForbiddenException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
  }

  @ExceptionHandler(ConflictException.class)
  static ProblemDetail conflict(ConflictException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
  }

  @ExceptionHandler(UnprocessableContentException.class)
  static ProblemDetail unprocessable(UnprocessableContentException exception) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.UNPROCESSABLE_CONTENT, exception.getMessage());
  }

  @ExceptionHandler(RetryableException.class)
  static ProblemDetail retryable(RetryableException exception) {
    LOGGER.warn("Temporary application failure", exception);
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.SERVICE_UNAVAILABLE, "Service temporarily unavailable");
  }

  @ExceptionHandler(ConstraintViolationException.class)
  static ProblemDetail invalidParameters() {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request parameters");
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  static ProblemDetail invalidRequest() {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid HTTP request");
  }

  @ExceptionHandler(Exception.class)
  static ResponseEntity<ProblemDetail> unexpected(Exception exception) {
    if (exception instanceof ErrorResponse error) {
      var problem = ProblemDetail.forStatusAndDetail(error.getStatusCode(), "Invalid HTTP request");
      return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).body(problem);
    }
    LOGGER.error("Unhandled application failure", exception);
    return ResponseEntity.internalServerError()
        .body(
            ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error"));
  }
}
