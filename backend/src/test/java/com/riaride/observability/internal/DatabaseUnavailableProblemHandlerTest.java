package com.riaride.observability.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.orm.jpa.JpaSystemException;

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

  // The database stops while a pooled connection is in use: Hibernate reports it as a
  // JpaSystemException, whose cause carries the SQL state of the lost connection.
  @Requirement("RIA-175")
  @Test
  void shouldAnswer503WhenTheConnectionIsLostMidRequest() {
    var lost = new SQLException("terminating connection (synthetic)", "57P01");

    var problem =
        new DatabaseUnavailableProblemHandler()
            .jpaSystemFailure(new JpaSystemException(new RuntimeException(lost)));

    assertThat(problem.getStatus()).isEqualTo(503);
  }

  @Requirement("RIA-175")
  @Test
  void shouldAnswer503WhenTheConnectionIsClosed() {
    var closed = new SQLException("This connection has been closed. (synthetic)", "08003");

    var problem =
        new DatabaseUnavailableProblemHandler()
            .jpaSystemFailure(new JpaSystemException(new RuntimeException(closed)));

    assertThat(problem.getStatus()).isEqualTo(503);
  }

  @Requirement("RIA-175")
  @Test
  void shouldNotHideAnUnrelatedJpaFailure() {
    var other = new SQLException("syntax error (synthetic)", "42601");
    var failure = new JpaSystemException(new RuntimeException(other));

    assertThatThrownBy(() -> new DatabaseUnavailableProblemHandler().jpaSystemFailure(failure))
        .isSameAs(failure);
  }
}
