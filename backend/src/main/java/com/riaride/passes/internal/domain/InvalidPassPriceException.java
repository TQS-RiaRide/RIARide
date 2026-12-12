package com.riaride.passes.internal.domain;

/**
 * Thrown when a pass price breaks a limit (RIA-121).
 *
 * <p>The field is the request field the value came from; the message explains the limit and never
 * repeats the rejected value (QA Manual 3.4).
 */
public class InvalidPassPriceException extends RuntimeException {

  private final String field;

  /**
   * Creates the exception.
   *
   * @param field the request field the rejected value came from
   * @param message the limit that was broken, without the rejected value
   */
  public InvalidPassPriceException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
