package com.riaride.observability.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

// Unit test (Surefire): a request that cannot reach the database (RIA-175).
class DatabaseUnavailableProblemHandlerTest {

  @Requirement("RIA-175")
  @Test
  void shouldAnswer503WithoutTheDriverMessage() {
    var failure =
        new DataAccessResourceFailureException("Connection to postgres:5432 refused (synthetic)");

    var problem = new DatabaseUnavailableProblemHandler().databaseUnavailable(failure);

    assertThat(problem.getStatus()).isEqualTo(503);
    assertThat(problem.getTitle()).isEqualTo("Service unavailable");
    assertThat(problem.getDetail()).doesNotContain("postgres", "5432");
  }
}
