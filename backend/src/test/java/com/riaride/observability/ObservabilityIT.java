package com.riaride.observability;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// Integration test (Failsafe): where Actuator answers and what the API's errors carry (RIA-175).
// A real server, so the public port and the management port are both open, as in Compose. The
// metrics registry is on (@AutoConfigureMetrics): Spring Boot turns metrics export off in tests.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureMetrics
class ObservabilityIT {

  // Brave's trace ids: 128 bits, as 32 hex digits (or 64 bits, 16 digits).
  static final String TRACE_ID = "[0-9a-f]{16}([0-9a-f]{16})?";

  @LocalServerPort private int port;

  @LocalManagementPort private int managementPort;

  @Requirement("RIA-175")
  @Test
  void shouldServeTheMetricsOnTheManagementPort() {
    given()
        .port(managementPort)
        .when()
        .get("/actuator/prometheus")
        .then()
        .statusCode(200)
        .body(containsString("riaride_health_up{"))
        .body(containsString("component=\"database\""))
        .body(containsString("jvm_memory_used_bytes"))
        .body(containsString("hikaricp_connections_active"));
  }

  @Requirement("RIA-175")
  @Test
  void shouldNotServeTheMetricsOnThePublicPort() {
    given()
        .port(port)
        .when()
        .get("/actuator/prometheus")
        .then()
        .statusCode(401)
        .body(not(containsString("jvm_memory_used_bytes")));
  }

  // The public port keeps /actuator/health for the container health checks and the frontend,
  // with the status only.
  @Requirement("RIA-175")
  @Test
  void shouldShowOnlyTheStatusOnThePublicPort() {
    given()
        .port(port)
        .when()
        .get("/actuator/health")
        .then()
        .statusCode(200)
        .body(equalTo("{\"status\":\"UP\"}"));
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowTheDatabaseInTheDependenciesGroup() {
    given()
        .port(managementPort)
        .when()
        .get("/actuator/health/dependencies")
        .then()
        .body("components.db.status", equalTo("UP"));
  }

  // The security filter's problem details carry it too.
  @Requirement("RIA-175")
  @Test
  void shouldAddTheTraceIdToAProblemDetail() {
    given()
        .port(port)
        .when()
        .get("/api/v1/me")
        .then()
        .statusCode(401)
        .contentType("application/problem+json")
        .body("traceId", matchesPattern(TRACE_ID));
  }

  // A Spring MVC error, answered by Spring Boot's problem details handler.
  @Requirement("RIA-175")
  @Test
  void shouldAddTheTraceIdToAProblemDetailFromSpringMvc() {
    given()
        .port(port)
        .contentType("application/json")
        .body("{not json")
        .when()
        .post("/api/v1/guests")
        .then()
        .statusCode(400)
        .body("traceId", matchesPattern(TRACE_ID));
  }
}
