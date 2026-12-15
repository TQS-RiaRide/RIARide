package com.riaride.backoffice.internal.web;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import com.riaride.telemetry.VehicleTelemetryReceived;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Integration test (Failsafe): GET /actuator/prometheus (RIA-123) serves the technical metrics in
// the Prometheus exposition format, anonymously, on Actuator's management port, which only the
// Compose network reaches (RIA-175), and no other actuator endpoint is exposed. A real server, so
// the management port is open; the API is still called through MockMvc.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class PrometheusMetricsIT {

  private static final String MANAGER = "manager-token";
  private static final String ADMIN = "admin-token";

  @Autowired private MockMvc mvc;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private Clock clock;

  @LocalManagementPort private int managementPort;

  @MockitoBean private JwtDecoder jwtDecoder;

  @BeforeEach
  void tokens() {
    when(jwtDecoder.decode(MANAGER)).thenReturn(jwt(MANAGER, "HOTEL_MANAGER"));
    when(jwtDecoder.decode(ADMIN)).thenReturn(jwt(ADMIN, "ADMIN"));
  }

  private static Jwt jwt(String token, String role) {
    return Jwt.withTokenValue(token)
        .header("alg", "RS256")
        .subject(UUID.randomUUID().toString())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private String getBody(String path, String token) throws Exception {
    var request = get(path);
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  // The exposition, as Prometheus reads it: on the management port, without a token.
  private String exposition() {
    return given()
        .port(managementPort)
        .when()
        .get("/actuator/prometheus")
        .then()
        .statusCode(200)
        .contentType(startsWith("text/plain"))
        .extract()
        .asString();
  }

  private void publishReadingTwoSecondsOld() {
    events.publishEvent(
        new VehicleTelemetryReceived(
            "EB-PROM",
            "msg-prom",
            clock.instant().minusSeconds(2),
            80,
            null,
            "LOCKED",
            40.6405,
            -8.7538));
  }

  // The number on the line of this series, whose name is followed by a space or a brace, never a
  // bare prefix: riaride_api_latency_seconds_max shares the prefix of the quantile series.
  private static double valueOf(String exposition, String series) {
    var line =
        Pattern.compile(
            "^" + Pattern.quote(series) + "(?:\\{[^}]*\\})? (\\S+)$", Pattern.MULTILINE);
    var matcher = line.matcher(exposition);
    assertThat(matcher.find()).as("series %s in the exposition", series).isTrue();
    return Double.parseDouble(matcher.group(1));
  }

  @Test
  @Requirement("RIA-123")
  void shouldExposeTheTechnicalMetricsInPrometheusFormat() throws Exception {
    getBody("/api/v1/tech-metrics", MANAGER);
    publishReadingTwoSecondsOld();

    assertThat(exposition())
        .contains("riaride_api_latency_seconds{quantile=\"0.95\"")
        .contains("riaride_api_requests_total")
        .contains("riaride_api_server_errors_total")
        .contains("riaride_telemetry_lag_seconds");
  }

  // RIA-143: the SLO1 alert takes the p95 of booking and starting a trip from these buckets, and
  // compares it with 500 ms; a bucket exactly at 500 ms makes that comparison exact.
  @Test
  @Requirement("RIA-123")
  void shouldExposeAnApiLatencyBucketAtTheFiveHundredMillisecondTarget() throws Exception {
    getBody("/api/v1/tech-metrics", MANAGER);

    assertThat(exposition())
        .containsPattern(
            Pattern.compile(
                "^http_server_requests_seconds_bucket\\{[^}]*le=\"0\\.5\"[^}]*\\} ",
                Pattern.MULTILINE));
  }

  // RIA-143: the active trips and bookings, read on a schedule by the trips module.
  @Test
  @Requirement("RIA-123")
  void shouldExposeTheActiveTripsAndReservations() {
    assertThat(exposition())
        .containsPattern(Pattern.compile("^riaride_trips_active(\\{[^}]*\\})? ", Pattern.MULTILINE))
        .containsPattern(
            Pattern.compile("^riaride_reservations_active(\\{[^}]*\\})? ", Pattern.MULTILINE));
  }

  // RIA-143: the SLO3 alert takes the p95 of the lag from this histogram, and compares it with
  // 5 s; a bucket exactly at 5 s makes that comparison exact.
  @Test
  @Requirement("RIA-123")
  void shouldExposeTheTelemetryLagHistogramWithABucketAtFiveSeconds() {
    publishReadingTwoSecondsOld();

    assertThat(exposition())
        .containsPattern(
            Pattern.compile(
                "^riaride_telemetry_reading_lag_seconds_bucket\\{[^}]*le=\"5\\.0\"[^}]*\\} ",
                Pattern.MULTILINE));
  }

  @Test
  @Requirement("RIA-123")
  void shouldServeTheSameTelemetryLagAndServerErrorsAsTheMetricsEndpoint() throws Exception {
    publishReadingTwoSecondsOld();

    var json = getBody("/api/v1/tech-metrics", MANAGER);
    var exposition = exposition();

    assertThat(json).contains("\"telemetryLagSeconds\":2.0");
    assertThat(valueOf(exposition, "riaride_telemetry_lag_seconds")).isEqualTo(2.0);
    var serverErrors = Pattern.compile("\"serverErrors\":(\\d+)").matcher(json);
    assertThat(serverErrors.find()).isTrue();
    assertThat((long) valueOf(exposition, "riaride_api_server_errors_total"))
        .isEqualTo(Long.parseLong(serverErrors.group(1)));
  }

  @ParameterizedTest(name = "{0} is not exposed")
  @Requirement("RIA-123")
  @ValueSource(
      strings = {"/actuator/env", "/actuator/metrics", "/actuator/heapdump", "/actuator/beans"})
  void shouldNotExposeOtherActuatorEndpoints(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + ADMIN))
        .andExpect(status().isNotFound());
    given().port(managementPort).when().get(path).then().statusCode(404);
  }

  // RIA-175: the public port no longer serves the metrics, with or without a token.
  @Test
  @Requirement("RIA-175")
  void shouldNotServeTheMetricsOnThePublicPort() throws Exception {
    mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/prometheus").header(HttpHeaders.AUTHORIZATION, "Bearer " + ADMIN))
        .andExpect(status().isNotFound());
  }

  @Test
  @Requirement("RIA-123")
  void shouldRejectAPathThatClimbsToTheActuator() throws Exception {
    mvc.perform(get("/api/v1/..;/..;/actuator/prometheus")).andExpect(status().isBadRequest());
  }
}
