package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.MonthNotStartedException;
import java.util.List;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Maps KPI request errors (RIA-122) to RFC 9457 problem details; a 400 names the month in
// "invalid-params". Details never repeat the submitted value.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = KpiController.class)
class KpiProblemHandler {

  static final String INVALID_MONTH = "Invalid month";

  @ExceptionHandler(InvalidMonthException.class)
  ProblemDetail invalidMonth(InvalidMonthException exception) {
    return invalid(exception.getMessage());
  }

  @ExceptionHandler(MonthNotStartedException.class)
  ProblemDetail monthNotStarted(MonthNotStartedException exception) {
    return invalid("A month that has not started has no KPIs.");
  }

  private static ProblemDetail invalid(String reason) {
    var problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The month is not valid.");
    problem.setTitle(INVALID_MONTH);
    problem.setProperty("invalid-params", List.of(Map.of("name", "month", "reason", reason)));
    return problem;
  }
}
