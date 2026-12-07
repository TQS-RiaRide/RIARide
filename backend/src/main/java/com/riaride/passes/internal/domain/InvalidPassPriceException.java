package com.riaride.passes.internal.domain;

// A pass price breaks a limit (RIA-121). The field is the request field the value came from; the
// message explains the limit and never repeats the rejected value (QA Manual 3.4).
public class InvalidPassPriceException extends RuntimeException {

  private final String field;

  public InvalidPassPriceException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
