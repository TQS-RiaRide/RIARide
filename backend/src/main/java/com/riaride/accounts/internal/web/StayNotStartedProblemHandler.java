package com.riaride.accounts.internal.web;

import com.riaride.accounts.StayNotStartedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// RIA-1141: for every controller, since sign-up, purchase, booking and trip start, in three
// modules, refuse a stay that has not started the same way. "checkIn" carries the date, so a
// client can show it in the guest's language.
@RestControllerAdvice
class StayNotStartedProblemHandler {

  @ExceptionHandler(StayNotStartedException.class)
  ProblemDetail stayNotStarted(StayNotStartedException exception) {
    var problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, exception.getMessage());
    problem.setTitle("Stay not started");
    problem.setProperty("checkIn", exception.checkIn().toString());
    return problem;
  }
}
