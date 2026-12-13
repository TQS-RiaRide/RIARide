package com.riaride.observability.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;

// Unit test (Surefire): the gauge riaride_health_up, one per component (RIA-175). The statuses
// stand in for the health endpoint: its HealthDescriptor is sealed, so it cannot be mocked.
class HealthMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  // Health path ("" for the overall status) to its status; absent: the component does not exist.
  private final Map<String, Status> statuses = new HashMap<>();
  private final Map<String, RuntimeException> failures = new HashMap<>();
  private HealthMetrics metrics;

  @BeforeEach
  void bind() {
    @SuppressWarnings("unchecked")
    ObjectProvider<HealthEndpoint> provider = mock(ObjectProvider.class);
    metrics =
        new HealthMetrics(provider, Duration.ofSeconds(10)) {
          @Override
          Status status(String path) {
            if (failures.containsKey(path)) {
              throw failures.get(path);
            }
            return statuses.get(path);
          }
        };
    metrics.bindTo(registry);
  }

  // As the refresh thread does, then the gauge as Prometheus reads it.
  private double gauge(String component) {
    metrics.refresh();
    return registry.get("riaride.health.up").tag("component", component).gauge().value();
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowAnUpComponentAsOne() {
    statuses.put("db", Status.UP);

    assertThat(gauge("database")).isEqualTo(1);
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowADownComponentAsZero() {
    statuses.put("keycloak", Status.DOWN);

    assertThat(gauge("keycloak")).isZero();
  }

  // The backend's own tile is the overall status, which is DOWN when any component is.
  @Requirement("RIA-175")
  @Test
  void shouldShowTheOverallStatusAsTheBackend() {
    statuses.put("", Status.DOWN);

    assertThat(gauge("backend")).isZero();
  }

  // Before the first refresh there is no value yet.
  @Requirement("RIA-175")
  @Test
  void shouldShowNoValueBeforeTheFirstRefresh() {
    assertThat(registry.get("riaride.health.up").tag("component", "database").gauge().value())
        .isNaN();
  }

  // A health check that throws counts as DOWN.
  @Requirement("RIA-175")
  @Test
  void shouldShowAFailingCheckAsZero() {
    failures.put("db", new IllegalStateException("synthetic"));

    assertThat(gauge("database")).isZero();
  }

  // MQTT turned off: there is no indicator, so no value, not DOWN.
  @Requirement("RIA-175")
  @Test
  void shouldShowNoValueForAComponentThatDoesNotExist() {
    assertThat(gauge("mqtt")).isNaN();
  }
}
