package com.riaride.trips.internal.persistence;

import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;

// The name of the database constraint that refused a write, read from Hibernate's
// ConstraintViolationException in the cause chain. Spring wraps it in a
// DataIntegrityViolationException, whose own message holds the SQL and its values, so only the
// name is kept. Empty when no cause names a constraint.
public final class ViolatedConstraint {

  private ViolatedConstraint() {}

  public static Optional<String> of(Throwable failure) {
    for (var cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && violation.getConstraintName() != null) {
        return Optional.of(violation.getConstraintName());
      }
    }
    return Optional.empty();
  }
}
