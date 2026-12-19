package com.riaride.observability;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.riaride.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// Integration test (Failsafe): ECS structured logs (as configured in Compose) emit valid JSON
// with trace.id and never leak email, password, Bearer token, or stay code (RIA-175).
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "logging.structured.format.console=ecs",
      "logging.level.com.riaride=DEBUG",
      "logging.level.org.springframework.web.servlet.DispatcherServlet=DEBUG",
    })
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class StructuredLoggingRedactionIT {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String EMAIL = "ecs.check.guest@example.test";
  private static final String PASSWORD = "Ecs-Synthetic-Pass-2026";
  private static final String STAY_CODE = "ECS7Q2KP";
  private static final String BEARER_TOKEN =
      "eyJhbGciOiJSUzI1NiJ9.ecs-synthetic-payload.ecs-synthetic-sig";

  @LocalServerPort private int port;

  @Requirement("RIA-175")
  @Test
  void shouldWriteEcsJsonLogsWithoutPersonalDataOrTokens(CapturedOutput output) throws Exception {
    String signUpTraceId =
        given()
            .port(port)
            .contentType("application/json")
            .body(
                """
                {"email": "%s", "password": "%s", "stayCode": "%s", "locale": "pt"}
                """
                    .formatted(EMAIL, PASSWORD, STAY_CODE))
            .when()
            .post("/api/v1/guests")
            .then()
            .statusCode(422)
            .contentType("application/problem+json")
            .body("traceId", matchesPattern(ObservabilityIT.TRACE_ID))
            .extract()
            .path("traceId");

    String authTraceId =
        given()
            .port(port)
            .header("Authorization", "Bearer " + BEARER_TOKEN)
            .when()
            .get("/api/v1/me")
            .then()
            .statusCode(401)
            .contentType("application/problem+json")
            .body("traceId", matchesPattern(ObservabilityIT.TRACE_ID))
            .extract()
            .path("traceId");
    assertThat(authTraceId).matches(ObservabilityIT.TRACE_ID);

    var jsonLines = output.getOut().lines().filter(line -> line.startsWith("{")).toList();
    assertThat(jsonLines).isNotEmpty();

    var foundSignUpTrace = false;
    for (var line : jsonLines) {
      var node = JSON.readTree(line);
      if (signUpTraceId.equals(node.path("traceId").asText())) {
        foundSignUpTrace = true;
      }
    }
    assertThat(foundSignUpTrace)
        .as("expected at least one ECS JSON log line with traceId=%s", signUpTraceId)
        .isTrue();

    assertThat(output.getOut())
        .doesNotContain(
            EMAIL, PASSWORD, STAY_CODE, BEARER_TOKEN, "ecs-synthetic-payload", "ecs-synthetic-sig");
  }
}
