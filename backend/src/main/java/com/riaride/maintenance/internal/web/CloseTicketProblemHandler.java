package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.TicketNotFoundException;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.NotAssignedTechnicianException;
import com.riaride.maintenance.internal.domain.TicketNotOpenException;
import java.util.List;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// Maps the errors of closing a ticket (RIA-94) to RFC 9457 problem details. Details never repeat
// the ticket id or name a technician.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = CloseTicketController.class)
class CloseTicketProblemHandler {

  static final String CLOSE_REFUSED = "Close refused";
  static final String INVALID_CLOSE = "Invalid close";

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail invalidTicketId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid ticket id", "The ticket id must be a UUID.");
  }

  // A note that is too long (RIA-1145); the reason never repeats it.
  @ExceptionHandler(InvalidTicketException.class)
  ProblemDetail invalidNote(InvalidTicketException exception) {
    var problem = problem(HttpStatus.BAD_REQUEST, INVALID_CLOSE, "The close has an invalid field.");
    problem.setProperty(
        "invalid-params",
        List.of(Map.of("name", exception.getField(), "reason", exception.getMessage())));
    return problem;
  }

  // Jackson's message quotes the body, so it is not returned.
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    return problem(HttpStatus.BAD_REQUEST, INVALID_CLOSE, "The request body is not valid JSON.");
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
