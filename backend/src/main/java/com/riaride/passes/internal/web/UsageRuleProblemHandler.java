package com.riaride.passes.internal.web;

import com.riaride.passes.internal.application.HotelNotFoundException;
import com.riaride.passes.internal.application.HotelRuleAccessDeniedException;
import com.riaride.passes.internal.application.UsageRuleChangedConcurrentlyException;
import com.riaride.passes.internal.domain.InvalidUsageRuleException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Maps rule-of-use errors (RIA-96, RIA-3823) to RFC 9457 problem details. A 400 names each invalid
// field in "invalid-params" (RFC 9457, section 3), as for hubs. Details never repeat the submitted
// values.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(
    assignableTypes = {UsageRuleController.class, HotelVehicleTypeRuleController.class})
class UsageRuleProblemHandler {

  static final String INVALID_RULE = "Invalid rule of use";
  private static final String DETAIL = "The rules of use are not valid.";

  @ExceptionHandler(InvalidUsageRuleException.class)
  ProblemDetail invalidRule(InvalidUsageRuleException exception) {
    return InvalidParams.of(INVALID_RULE, DETAIL, exception.getField(), exception.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail invalidRequest(MethodArgumentNotValidException exception) {
    return InvalidParams.of(INVALID_RULE, DETAIL, exception);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    return InvalidParams.of(INVALID_RULE, DETAIL, exception);
  }

  @ExceptionHandler(UsageRuleChangedConcurrentlyException.class)
  ProblemDetail changedConcurrently(UsageRuleChangedConcurrentlyException exception) {
    return InvalidParams.problem(
        HttpStatus.CONFLICT, "Rules of use changed concurrently", exception.getMessage());
  }

  @ExceptionHandler(HotelNotFoundException.class)
  ProblemDetail hotelNotFound(HotelNotFoundException exception) {
    return InvalidParams.problem(HttpStatus.NOT_FOUND, "Hotel not found", exception.getMessage());
  }

  @ExceptionHandler(HotelRuleAccessDeniedException.class)
  ProblemDetail hotelAccessDenied(HotelRuleAccessDeniedException exception) {
    return InvalidParams.problem(
        HttpStatus.FORBIDDEN, "Hotel rule forbidden", exception.getMessage());
  }
}
