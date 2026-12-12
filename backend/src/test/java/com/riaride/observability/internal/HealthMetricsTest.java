package com.riaride.observability.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;

// Unit test (Surefire): the gauge riaride_health_up, one per component (RIA-175).
class HealthMetricsTest {

  private final HealthEndpoint health = mock(HealthEndpoint.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private HealthMetrics metrics;

  @BeforeEach
  void bind() {
    @SuppressWarnings("unchecked")
    ObjectProvider<HealthEndpoint> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(health);
    metrics = new HealthMetrics(provider, Duration.ofSeconds(10));
    metrics.bindTo(registry);
  }

  private static HealthDescriptor status(Status status) {
    var descriptor = mock(HealthDescriptor.class);
    when(descriptor.getStatus()).thenReturn(status);
    return descriptor;
  }

  // As the refresh thread does, then the gauge as Prometheus reads it.
  private double gauge(String component) {
    metrics.refresh();
    return registry.get("riaride.health.up").tag("component", component).gauge().value();
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowAnUpComponentAsOne() {
    var up = status(Status.UP);
    when(health.healthForPath("db")).thenReturn(up);

    assertThat(gauge("database")).isEqualTo(1);
  }

  @Requirement("RIA-175")
  @Test
  void shouldShowADownComponentAsZero() {
    var down = status(Status.DOWN);
    when(health.healthForPath("keycloak")).thenReturn(down);

    assertThat(gauge("keycloak")).isZero();
  }

  // The backend's own tile is the overall status, which is DOWN when any component is.
  @Requirement("RIA-175")
  @Test
  void shouldShowTheOverallStatusAsTheBackend() {
    var down = status(Status.DOWN);
    when(health.health()).thenReturn(down);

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
    when(health.healthForPath("db")).thenThrow(new IllegalStateException("synthetic"));

    assertThat(gauge("database")).isZero();
  }

  // MQTT turned off: there is no indicator, so no value, not DOWN.
  @Requirement("RIA-175")
  @Test
  void shouldShowNoValueForAComponentThatDoesNotExist() {
    when(health.healthForPath("mqtt")).thenReturn(null);

    assertThat(gauge("mqtt")).isNaN();
  }
}
