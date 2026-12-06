package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.TicketNotFoundException;
import com.riaride.maintenance.internal.domain.NotAssignedTechnicianException;
import com.riaride.maintenance.internal.domain.TicketNotOpenException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// Maps the errors of closing a ticket (RIA-94) to RFC 9457 problem details. Details never repeat
// the ticket id or name a technician.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = CloseTicketController.class)
class CloseTicketProblemHandler {

  static final String CLOSE_REFUSED = "Close refused";

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail invalidTicketId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid ticket id", "The ticket id must be a UUID.");
  }

  @ExceptionHandler(TicketNotFoundException.class)
  ProblemDetail ticketNotFound(TicketNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Ticket not found", exception.getMessage());
  }

  @ExceptionHandler(NotAssignedTechnicianException.class)
  ProblemDetail notAssigned(NotAssignedTechnicianException exception) {
    return problem(HttpStatus.FORBIDDEN, CLOSE_REFUSED, exception.getMessage());
  }

  @ExceptionHandler(TicketNotOpenException.class)
  ProblemDetail ticketNotOpen(TicketNotOpenException exception) {
    return problem(HttpStatus.CONFLICT, CLOSE_REFUSED, exception.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
