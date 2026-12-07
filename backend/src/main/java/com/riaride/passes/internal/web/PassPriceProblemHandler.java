package com.riaride.passes.internal.web;

import com.riaride.passes.internal.application.PassPriceNotSetException;
import com.riaride.passes.internal.domain.InvalidPassPriceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// Maps pass price errors (RIA-121) to RFC 9457 problem details, as for the rules of use.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = PassPriceController.class)
class PassPriceProblemHandler {

  private static final Logger log = LoggerFactory.getLogger(PassPriceProblemHandler.class);
  static final String INVALID_PRICE = "Invalid pass price";
  private static final String DETAIL = "The pass price is not valid.";

  @ExceptionHandler(InvalidPassPriceException.class)
  ProblemDetail invalidPrice(InvalidPassPriceException exception) {
    return InvalidParams.of(INVALID_PRICE, DETAIL, exception.getField(), exception.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail invalidRequest(MethodArgumentNotValidException exception) {
    return InvalidParams.of(INVALID_PRICE, DETAIL, exception);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    return InvalidParams.of(INVALID_PRICE, DETAIL, exception);
  }

  // The path names a pass type that does not exist; the value is not repeated.
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail unknownPassType(MethodArgumentTypeMismatchException exception) {
    return InvalidParams.problem(
        HttpStatus.NOT_FOUND,
        "Unknown pass type",
        "The pass types are ONE_DAY, THREE_DAY and STAY.");
  }

  // The V4 migration seeds every price, so this is a broken database, not a client error.
  @ExceptionHandler(PassPriceNotSetException.class)
  ProblemDetail priceNotSet(PassPriceNotSetException exception) {
    log.error("Pass price change failed: {}", exception.getMessage());
    return InvalidParams.problem(
        HttpStatus.SERVICE_UNAVAILABLE, "Pass prices not set", exception.getMessage());
  }
}
