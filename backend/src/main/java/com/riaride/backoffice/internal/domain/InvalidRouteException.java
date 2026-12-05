package com.riaride.backoffice.internal.domain;

// A route breaks one of its rules (RIA-115). The field is the request field the value came from;
// the message explains the rule and never repeats the rejected value (QA Manual 3.4).
public class InvalidRouteException extends RuntimeException {

  private final String field;

  public InvalidRouteException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
