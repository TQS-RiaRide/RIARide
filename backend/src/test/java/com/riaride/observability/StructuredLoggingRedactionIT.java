package com.riaride.observability;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.riaride.TestcontainersConfiguration;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// Integration test (Failsafe): ECS structured logs (as configured in Compose) emit valid JSON
// with trace.id and never leak email, password, Bearer token, or stay code (RIA-175).
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "logging.level.com.riaride=DEBUG",
      "logging.level.org.springframework.web.servlet.DispatcherServlet=DEBUG",
    })
@Import(TestcontainersConfiguration.class)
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
  void shouldWriteEcsJsonLogsWithoutPersonalDataOrTokens() throws Exception {
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    var context = root.getLoggerContext();
    var encoder = new StructuredLogEncoder();
    encoder.setContext(context);
    encoder.setFormat("ecs");
    encoder.start();
    var appender = new OutputStreamAppender<ILoggingEvent>();
    appender.setContext(context);
    appender.setEncoder(encoder);
    var buffer = new ByteArrayOutputStream();
    appender.setOutputStream(buffer);
    appender.start();

    String signUpTraceId;
    root.addAppender(appender);
    try {
      signUpTraceId =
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
    } finally {
      root.detachAppender(appender);
      appender.stop();
      encoder.stop();
    }

    String ecsOutput = buffer.toString(StandardCharsets.UTF_8);
    var jsonLines = ecsOutput.lines().filter(line -> line.startsWith("{")).toList();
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

    assertThat(ecsOutput)
        .doesNotContain(
            EMAIL, PASSWORD, STAY_CODE, BEARER_TOKEN, "ecs-synthetic-payload", "ecs-synthetic-sig");
  }
}
