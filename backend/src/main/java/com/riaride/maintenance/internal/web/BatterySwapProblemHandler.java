package com.riaride.maintenance.internal.web;

import com.riaride.fleet.VehicleRetiredException;
import com.riaride.maintenance.internal.application.TicketNotFoundException;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.NotABatteryTicketException;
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

// Maps the errors of recording a battery swap (RIA-3822) to RFC 9457 problem details.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = BatterySwapController.class)
class BatterySwapProblemHandler {

  static final String SWAP_REFUSED = "Battery swap refused";
  static final String INVALID_SWAP = "Invalid battery swap";

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail invalidTicketId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid ticket id", "The ticket id must be a UUID.");
  }

  @ExceptionHandler(InvalidTicketException.class)
  ProblemDetail invalidNote(InvalidTicketException exception) {
    var problem =
        problem(HttpStatus.BAD_REQUEST, INVALID_SWAP, "The battery swap has an invalid field.");
    problem.setProperty(
        "invalid-params",
        List.of(Map.of("name", exception.getField(), "reason", exception.getMessage())));
    return problem;
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    return problem(HttpStatus.BAD_REQUEST, INVALID_SWAP, "The request body is not valid JSON.");
  }

  @ExceptionHandler(TicketNotFoundException.class)
  ProblemDetail ticketNotFound(TicketNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Ticket not found", exception.getMessage());
  }

  @ExceptionHandler(NotAssignedTechnicianException.class)
  ProblemDetail notAssigned(NotAssignedTechnicianException exception) {
    return problem(HttpStatus.FORBIDDEN, SWAP_REFUSED, exception.getMessage());
  }

  @ExceptionHandler({
    TicketNotOpenException.class,
    NotABatteryTicketException.class,
    VehicleRetiredException.class
  })
  ProblemDetail conflict(RuntimeException exception) {
    return problem(HttpStatus.CONFLICT, SWAP_REFUSED, exception.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
