package com.riaride.fleet.internal.domain;

/**
 * Thrown when a hub detail breaks a rule.
 *
 * <p>The field is the request field the value came from; the message explains the rule and never
 * repeats the rejected value (QA Manual 3.4).
 */
public class InvalidHubException extends RuntimeException {

  private final String field;

  /**
   * Creates the exception for a field.
   *
   * @param field the request field the rejected value came from
   * @param message the rule that was broken, without the rejected value
   */
  public InvalidHubException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
