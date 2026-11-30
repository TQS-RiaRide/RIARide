package com.riaride.accounts.internal.web;

import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Problem details (RFC 9457) for the technician list (RIA-93). The exception's message holds only
// an HTTP status or exception class names, so it is logged; the answer stays generic.
@RestControllerAdvice(assignableTypes = TechnicianController.class)
class TechnicianProblemHandler {

  private static final Logger log = LoggerFactory.getLogger(TechnicianProblemHandler.class);

  @ExceptionHandler(TechnicianDirectoryUnavailableException.class)
  ProblemDetail unavailable(TechnicianDirectoryUnavailableException exception) {
    log.warn("Technician list failed: {}", exception.getMessage());
    var problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.SERVICE_UNAVAILABLE,
            "The list of technicians cannot be read right now. Try again in a moment.");
    problem.setTitle("Technicians unavailable");
    return problem;
  }
}
