package com.riaride.backoffice.internal.web;

// The month query parameter is not a month written as YYYY-MM (RIA-122).
class InvalidMonthException extends RuntimeException {

  InvalidMonthException() {
    super("The month must be written as YYYY-MM.");
  }
}
