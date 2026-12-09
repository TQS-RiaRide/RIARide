package com.riaride.passes.internal.web;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import tools.jackson.core.JacksonException;

// The 400 problem details of the backoffice settings (rules of use, RIA-96; pass prices, RIA-121):
// each invalid field is named in "invalid-params" (RFC 9457, section 3), and details never repeat
// the submitted values (QA Manual 3.4).
final class InvalidParams {

  static final String INVALID_PARAMS = "invalid-params";

  private InvalidParams() {}

  static ProblemDetail of(String title, String detail, String field, String reason) {
    return of(title, detail, List.of(param(field, reason)));
  }

  static ProblemDetail of(String title, String detail, MethodArgumentNotValidException exception) {
    return of(
        title,
        detail,
        exception.getBindingResult().getFieldErrors().stream()
            .map(error ->
                param(
                    error.getField(),
                    Objects.requireNonNullElse(
                        error.getDefaultMessage(), "The value is not valid.")))
            .toList());
  }

  // Jackson rejected a value, such as an amount that is not a whole number, or the body is not
  // JSON at all. Jackson's message quotes the value, so it is not returned.
  static ProblemDetail of(String title, String detail, HttpMessageNotReadableException exception) {
    if (exception.getMostSpecificCause() instanceof JacksonException jackson
        && !jackson.getPath().isEmpty()
        && jackson.getPath().getLast().getPropertyName() != null) {
      return of(
          title,
          detail,
          jackson.getPath().getLast().getPropertyName(),
          "The value does not have the expected type or format.");
    }
    return problem(HttpStatus.BAD_REQUEST, title, "The request body is not valid JSON.");
  }

  private static ProblemDetail of(String title, String detail, List<Map<String, String>> params) {
    var problem = problem(HttpStatus.BAD_REQUEST, title, detail);
    problem.setProperty(INVALID_PARAMS, params);
    return problem;
  }

  static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }

  private static Map<String, String> param(String name, String reason) {
    return Map.of("name", name, "reason", reason);
  }
}
