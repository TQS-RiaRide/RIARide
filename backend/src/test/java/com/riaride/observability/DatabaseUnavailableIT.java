package com.riaride.observability;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Integration test (Failsafe): the database stops while the backend runs (RIA-175, the failure
// scenarios of the story). The health shows it, the API answers 503 with a problem detail, and
// that problem detail's traceId finds the request's log lines and the exception. Its own context
// and PostgreSQL container, which the test stops; the context is closed after the class.
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    // A connection attempt gives up after 1 s instead of Hikari's 30 s.
    properties = "spring.datasource.hikari.connection-timeout=1000")
@Import(TestcontainersConfiguration.class)
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
class DatabaseUnavailableIT {

  @LocalServerPort private int port;

  @LocalManagementPort private int managementPort;

  @Autowired private PostgreSQLContainer postgres;

  @BeforeAll
  void stopTheDatabase() {
    postgres.stop();
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowTheDatabaseDown() {
    given()
        .port(managementPort)
        .when()
        .get("/actuator/health")
        .then()
        .statusCode(503)
        .body("status", equalTo("DOWN"))
        .body("components.db.status", equalTo("DOWN"));
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowTheBackendDownOnThePublicPort() {
    given()
        .port(port)
        .when()
        .get("/actuator/health")
        .then()
        .statusCode(503)
        .body("status", equalTo("DOWN"));
  }

  @Requirement("RIA-175")
  @Test
  void shouldLogTheCauseUnderTheTraceIdOfTheProblemDetail(CapturedOutput output) {
    String traceId =
        given()
            .port(port)
            .contentType("application/json")
            .body(
                """
                {"email": "rita.sousa@example.test", "password": "synthetic-pass-42",
                 "stayCode": "MRS7Q2KP"}
                """)
            .when()
            .post("/api/v1/guests")
            .then()
            // Shows the answer when it is not a 503: CI sometimes got a 401 here (RIA-133).
            .log()
            .ifValidationFails()
            .statusCode(503)
            .contentType("application/problem+json")
            .body("title", equalTo("Service unavailable"))
            .body("traceId", matchesPattern(ObservabilityIT.TRACE_ID))
            .extract()
            .path("traceId");

    var requestLines = output.getOut().lines().filter(line -> line.contains(traceId)).toList();
    assertThat(requestLines)
        .anySatisfy(line -> assertThat(line).contains("The database could not be reached"));
    // The stack trace follows the line that names the request's trace id.
    assertThat(output.getOut())
        .containsPattern("(?s)" + traceId + ".*The database could not be reached.*Exception");
    // The answer and the log hold no personal data from the request (QA Manual 3.4).
    assertThat(output.getOut())
        .doesNotContain("rita.sousa@example.test", "synthetic-pass-42", "MRS7Q2KP");
  }

  @Requirement("RIA-175")
  @Test
  void shouldNeverLogABearerTokenWhenTheDatabaseIsUnavailable(CapturedOutput output) {
    var syntheticToken = "eyJhbGciOiJSUzI1NiJ9.synthetic-token-payload.synthetic-signature";

    given()
        .port(port)
        .header("Authorization", "Bearer " + syntheticToken)
        .when()
        .get("/api/v1/me")
        .then()
        .statusCode(401)
        .contentType("application/problem+json")
        .body("traceId", matchesPattern(ObservabilityIT.TRACE_ID));

    assertThat(output.getOut())
        .doesNotContain(syntheticToken, "synthetic-token-payload", "synthetic-signature");
  }
}
