package com.riaride.observability.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// A request that cannot reach PostgreSQL (RIA-175): 503 with a problem detail, like every other
// error of the API, instead of the servlet container's 500 page. The exception is logged at ERROR
// with its stack trace, under the request's traceId, which the problem detail also carries
// (ProblemDetailTraceIdAdvice): the id in the answer finds the cause in Loki (QA Manual 4.3). The
// client sees no driver message or address. Last in order, so a module's own handler comes first.
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class DatabaseUnavailableProblemHandler {

  private static final Logger log =
      LoggerFactory.getLogger(DatabaseUnavailableProblemHandler.class);

  // DataAccessResourceFailureException: the connection failed in a query (Spring's translation of
  // a JDBC or JPA failure). CannotCreateTransactionException: it failed when the transaction began.
  @ExceptionHandler({
    DataAccessResourceFailureException.class,
    CannotCreateTransactionException.class
  })
  ProblemDetail databaseUnavailable(RuntimeException failure) {
    log.error("The database could not be reached", failure);
    var problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.SERVICE_UNAVAILABLE,
            "The service is temporarily unavailable. Try again in a few minutes.");
    problem.setTitle("Service unavailable");
    return problem;
  }
}
