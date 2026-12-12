package com.riaride.trips.internal.persistence;

import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;

/**
 * Reads the name of the database constraint that refused a write.
 *
 * <p>The name comes from Hibernate's ConstraintViolationException in the cause chain. Spring wraps
 * it in a DataIntegrityViolationException, whose own message holds the SQL and its values, so only
 * the name is kept.
 */
public final class ViolatedConstraint {

  private ViolatedConstraint() {}

  /**
   * Returns the name of the constraint that refused the write.
   *
   * @param failure the failure whose cause chain is searched; may be null
   * @return the first constraint name found, or empty when no cause names a constraint
   */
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
