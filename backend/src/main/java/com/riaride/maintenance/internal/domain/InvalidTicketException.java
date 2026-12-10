package com.riaride.maintenance.internal.domain;

/**
 * Signals that a ticket detail breaks a rule.
 *
 * <p>The field is the request field the value came from; the message explains the rule and never
 * repeats the rejected value (QA Manual 3.4).
 */
public class InvalidTicketException extends RuntimeException {

  private final String field;

  /**
   * Creates the exception for a request field and the rule its value breaks.
   *
   * @param field the request field the rejected value came from
   * @param message the rule, without the rejected value
   */
  public InvalidTicketException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
