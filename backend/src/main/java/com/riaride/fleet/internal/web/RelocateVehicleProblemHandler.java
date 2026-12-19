package com.riaride.fleet.internal.web;

import com.riaride.fleet.UnknownHubException;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.internal.application.HubFullException;
import com.riaride.fleet.internal.domain.VehicleNotRelocatableException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// Maps the refusals of moving a bike to another hub (RIA-133) to RFC 9457 problem details. A full
// hub or a bike that cannot move is 409: the request is valid, the state refuses it.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = RelocateVehicleController.class)
class RelocateVehicleProblemHandler {

  @ExceptionHandler(VehicleNotFoundException.class)
  ProblemDetail vehicleNotFound(VehicleNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Vehicle not found", "No bike has this id.");
  }

  @ExceptionHandler(UnknownHubException.class)
  ProblemDetail hubNotFound(UnknownHubException exception) {
    return problem(HttpStatus.NOT_FOUND, "Hub not found", exception.getMessage());
  }

  @ExceptionHandler(HubFullException.class)
  ProblemDetail hubFull(HubFullException exception) {
    return problem(HttpStatus.CONFLICT, "Hub full", exception.getMessage());
  }

  @ExceptionHandler(VehicleNotRelocatableException.class)
  ProblemDetail notRelocatable(VehicleNotRelocatableException exception) {
    return problem(HttpStatus.CONFLICT, "Bike cannot be moved", exception.getMessage());
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail invalidVehicleId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid vehicle id", "The vehicle id must be a UUID.");
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
