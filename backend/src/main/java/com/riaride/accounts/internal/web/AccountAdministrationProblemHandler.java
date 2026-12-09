package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.AccountNotFoundException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.domain.RoleNotAssignableException;
import com.riaride.accounts.internal.domain.SelfLockoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Problem details (RFC 9457) for account administration (RIA-113). An unavailable identity
// provider's message holds only an HTTP status or exception class names, so it is logged; the
// answer stays generic.
@RestControllerAdvice(assignableTypes = AccountAdministrationController.class)
class AccountAdministrationProblemHandler {

  private static final Logger log =
      LoggerFactory.getLogger(AccountAdministrationProblemHandler.class);

  @ExceptionHandler(AccountNotFoundException.class)
  ProblemDetail notFound(AccountNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Account not found", exception.getMessage());
  }

  @ExceptionHandler(RoleNotAssignableException.class)
  ProblemDetail notAssignable(RoleNotAssignableException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Role not assignable", exception.getMessage());
  }

  @ExceptionHandler(SelfLockoutException.class)
  ProblemDetail selfLockout(SelfLockoutException exception) {
    return problem(HttpStatus.CONFLICT, "Admin self-lockout", exception.getMessage());
  }

  @ExceptionHandler(IdentityProviderUnavailableException.class)
  ProblemDetail unavailable(IdentityProviderUnavailableException exception) {
    log.warn("Account administration failed: {}", exception.getMessage());
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Accounts unavailable",
        "Accounts cannot be read or changed right now. Try again in a moment.");
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
