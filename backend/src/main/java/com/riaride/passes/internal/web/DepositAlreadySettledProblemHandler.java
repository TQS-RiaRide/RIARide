package com.riaride.passes.internal.web;

import com.riaride.passes.internal.domain.DepositAlreadySettledException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Maps damage attribution on an already-settled deposit (RIA-114) to RFC 9457 409 Conflict so the
// maintenance ticket close rolls back instead of claiming a withholding that did not happen.
@RestControllerAdvice
class DepositAlreadySettledProblemHandler {

  @ExceptionHandler(DepositAlreadySettledException.class)
  ProblemDetail depositAlreadySettled(DepositAlreadySettledException exception) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    problem.setTitle("Deposit already settled");
    return problem;
  }
}
