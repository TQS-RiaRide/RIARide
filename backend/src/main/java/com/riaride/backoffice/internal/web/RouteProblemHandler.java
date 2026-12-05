package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.RouteHotelNotManagedException;
import com.riaride.backoffice.internal.application.RouteNotFoundException;
import com.riaride.backoffice.internal.domain.InvalidRouteException;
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
import tools.jackson.core.JacksonException;

// Maps route errors (RIA-115, RIA-116) to RFC 9457 problem details. A 400 names the invalid field
// in "invalid-params" (RFC 9457, section 3); details never repeat the submitted values.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = RouteController.class)
class RouteProblemHandler {

  private static final String INVALID_ROUTE = "Invalid route";
  private static final String DETAIL = "The route is not valid.";

  @ExceptionHandler(InvalidRouteException.class)
  ProblemDetail invalidRoute(InvalidRouteException exception) {
    return invalid(exception.getField(), exception.getMessage());
  }

  // Jackson rejected a value, such as a hub id that is not a UUID, or the body is not JSON at all.
  // Jackson's message quotes the value, so it is not returned. The field is the nearest named one
  // on the path: "hubIds" for its second element.
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException exception) {
    if (exception.getMostSpecificCause() instanceof JacksonException jackson) {
      var named =
          jackson.getPath().reversed().stream()
              .map(reference -> reference.getPropertyName())
              .filter(name -> name != null)
              .findFirst();
      if (named.isPresent()) {
        return invalid(named.get(), "The value does not have the expected type or format.");
      }
    }
    return problem(HttpStatus.BAD_REQUEST, INVALID_ROUTE, "The request body is not valid JSON.");
  }

  @ExceptionHandler(RouteHotelNotManagedException.class)
  ProblemDetail hotelNotManaged(RouteHotelNotManagedException exception) {
    return problem(HttpStatus.FORBIDDEN, "Hotel not managed", exception.getMessage());
  }

  @ExceptionHandler(RouteNotFoundException.class)
  ProblemDetail notFound(RouteNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Route not found", exception.getMessage());
  }

  // As for tickets and hubs: the path id is not a UUID. The value is not repeated.
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail malformedId(MethodArgumentTypeMismatchException exception) {
    return problem(HttpStatus.BAD_REQUEST, "Invalid route id", "The route id must be a UUID.");
  }

  private static ProblemDetail invalid(String field, String reason) {
    var problem = problem(HttpStatus.BAD_REQUEST, INVALID_ROUTE, DETAIL);
    problem.setProperty("invalid-params", List.of(Map.of("name", field, "reason", reason)));
    return problem;
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
