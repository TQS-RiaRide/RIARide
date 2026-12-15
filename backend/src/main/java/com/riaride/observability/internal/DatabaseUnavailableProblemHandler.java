package com.riaride.observability.internal;

import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.jpa.JpaSystemException;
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

  // SQL state classes of a lost connection: 08 (connection exception) and 57P (the server shut
  // down or was stopped, for example 57P01).
  private static final String CONNECTION_EXCEPTION_CLASS = "08";
  private static final String OPERATOR_INTERVENTION_CLASS = "57P";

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

  // The database stops while a pooled connection is in use: Hibernate reports it as a
  // JpaSystemException, not as a resource failure. Only a lost connection is a 503; any other
  // JPA failure keeps its own answer.
  @ExceptionHandler(JpaSystemException.class)
  ProblemDetail jpaSystemFailure(JpaSystemException failure) {
    if (!isLostConnection(failure)) {
      throw failure;
    }
    return databaseUnavailable(failure);
  }

  private static boolean isLostConnection(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql && isConnectionState(sql.getSQLState())) {
        return true;
      }
      if (cause.getCause() == cause) {
        return false;
      }
    }
    return false;
  }

  private static boolean isConnectionState(String sqlState) {
    return sqlState != null
        && (sqlState.startsWith(CONNECTION_EXCEPTION_CLASS)
            || sqlState.startsWith(OPERATOR_INTERVENTION_CLASS));
  }
}
