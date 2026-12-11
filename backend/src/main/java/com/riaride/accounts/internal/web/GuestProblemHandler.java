package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.EmailAlreadyRegisteredException;
import com.riaride.accounts.internal.application.GuestAccountNotFoundException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.application.IdentityRejectedException;
import com.riaride.accounts.internal.application.InvalidStayCodeException;
import com.riaride.accounts.internal.domain.CurrentStayNotEndedException;
import com.riaride.accounts.internal.domain.StayAlreadyEndedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Maps the errors of sign-up and of a returning guest's new stay (RIA-1142) to RFC 9457 problem
// details. Details never include a stay code, a password or whether a stay code exists
// (QA Manual 3.4).
@RestControllerAdvice(assignableTypes = {GuestController.class, GuestStayController.class})
class GuestProblemHandler {

  private static final Logger log = LoggerFactory.getLogger(GuestProblemHandler.class);

  @ExceptionHandler(InvalidStayCodeException.class)
  ProblemDetail invalidStayCode(InvalidStayCodeException exception) {
    return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid stay code", exception.getMessage());
  }

  @ExceptionHandler(StayAlreadyEndedException.class)
  ProblemDetail stayAlreadyEnded(StayAlreadyEndedException exception) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "Stay already ended",
        "This stay has already ended, so its code can no longer be used.");
  }

  @ExceptionHandler(CurrentStayNotEndedException.class)
  ProblemDetail currentStayNotEnded(CurrentStayNotEndedException exception) {
    return problem(HttpStatus.CONFLICT, "Current stay not ended", exception.getMessage());
  }

  @ExceptionHandler(GuestAccountNotFoundException.class)
  ProblemDetail guestAccountNotFound(GuestAccountNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Guest account not found", exception.getMessage());
  }

  @ExceptionHandler(EmailAlreadyRegisteredException.class)
  ProblemDetail emailAlreadyRegistered(EmailAlreadyRegisteredException exception) {
    return problem(HttpStatus.CONFLICT, "Email already registered", exception.getMessage());
  }

  // In practice, a concurrent request took the same stay code or email between the checks and
  // the write; a Keycloak user a sign-up created and no stored guest uses was already deleted.
  // The SQL message holds the values, so it is neither returned nor logged.
  @ExceptionHandler(DataIntegrityViolationException.class)
  ProblemDetail dataIntegrityViolation(DataIntegrityViolationException exception) {
    log.warn(
        "Guest account change rejected by a database constraint ({})",
        exception.getMostSpecificCause().getClass().getSimpleName());
    return problem(
        HttpStatus.CONFLICT,
        "Conflict",
        "The account conflicts with another request made at the same time. Try again.");
  }

  @ExceptionHandler(IdentityRejectedException.class)
  ProblemDetail identityRejected(IdentityRejectedException exception) {
    log.warn("Guest sign-up rejected by Keycloak: {}", exception.getMessage());
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "Account details rejected",
        "The email or password was not accepted. Check them and try again.");
  }

  // The message holds the HTTP status or says Keycloak was unreachable; the cause's class tells
  // a timeout from a refused connection. Response bodies are never logged.
  @ExceptionHandler(IdentityProviderUnavailableException.class)
  ProblemDetail identityProviderUnavailable(IdentityProviderUnavailableException exception) {
    var cause =
        exception.getCause() == null ? "none" : exception.getCause().getClass().getSimpleName();
    log.error("Guest sign-up failed: {} (cause: {})", exception.getMessage(), cause);
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Service Unavailable",
        "The account could not be created right now. Try again later.");
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
