package com.riaride.maintenance.internal.web;

import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import com.riaride.maintenance.internal.application.NotATechnicianException;
import com.riaride.maintenance.internal.application.TicketNotFoundException;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.TicketNotOpenException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;

// Maps ticket assignment errors (RIA-93) to RFC 9457 problem details. A 400 or 422 names the field
// in "invalid-params" (RFC 9457, section 3); details never repeat the submitted values or what the
// identity provider answered. Ordered first so it handles unreadable bodies before Spring Boot's
// default handler.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = TicketAssignmentController.class)
class TicketAssignmentProblemHandler {

  static final String INVALID_ASSIGNMENT = "Invalid assignment";
  static final String INVALID_PARAMS = "invalid-params";
  static final String TECHNICIAN_ID = "technicianId";

  private static final Logger log = LoggerFactory.getLogger(TicketAssignmentProblemHandler.class);

  @ExceptionHandler(InvalidTicketException.class)
  ProblemDetail invalidTicket(InvalidTicketException exception) {
    return withInvalidParam(
        problem(HttpStatus.BAD_REQUEST, INVALID_ASSIGNMENT, "The assignment has an invalid field."),
        exception.getField(),
        exception.getMessage());
  }

  // Jackson rejected a value of the wrong type, or the body is not JSON at all. Jackson's message
  // quotes the value, so it is not returned.
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    if (exception.getMostSpecificCause() instanceof JacksonException jackson
        && !jackson.getPath().isEmpty()
        && jackson.getPath().getLast().getPropertyName() != null) {
      return withInvalidParam(
          problem(
              HttpStatus.BAD_REQUEST, INVALID_ASSIGNMENT, "The assignment has an invalid field."),
          jackson.getPath().getLast().getPropertyName(),
          "The value does not have the expected type or format.");
    }
    return problem(
        HttpStatus.BAD_REQUEST, INVALID_ASSIGNMENT, "The request body is not valid JSON.");
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail invalidTicketId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid ticket id", "The ticket id must be a UUID.");
  }

  @ExceptionHandler(TicketNotFoundException.class)
  ProblemDetail ticketNotFound(TicketNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Ticket not found", exception.getMessage());
  }

  @ExceptionHandler(NotATechnicianException.class)
  ProblemDetail notATechnician(NotATechnicianException exception) {
    return withInvalidParam(
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "Not a technician",
            "The ticket can only be assigned to a technician."),
        TECHNICIAN_ID,
        exception.getMessage());
  }

  @ExceptionHandler(TicketNotOpenException.class)
  ProblemDetail ticketNotOpen(TicketNotOpenException exception) {
    return problem(HttpStatus.CONFLICT, "Assignment refused", exception.getMessage());
  }

  // The message holds the HTTP status or says Keycloak was unreachable; the cause's class tells
  // a timeout from a refused connection. Neither is returned, and response bodies are never logged.
  @ExceptionHandler(TechnicianDirectoryUnavailableException.class)
  ProblemDetail identityProviderUnavailable(TechnicianDirectoryUnavailableException exception) {
    var cause =
        exception.getCause() == null ? "none" : exception.getCause().getClass().getSimpleName();
    log.error("Technician check failed: {} (cause: {})", exception.getMessage(), cause);
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Service Unavailable",
        "The technician could not be checked right now. Try again later.");
  }

  private static ProblemDetail withInvalidParam(
      ProblemDetail problem, String field, String reason) {
    problem.setProperty(INVALID_PARAMS, List.of(Map.of("name", field, "reason", reason)));
    return problem;
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
