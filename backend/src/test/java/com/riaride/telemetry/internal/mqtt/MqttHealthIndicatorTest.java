package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

// Unit test (Surefire): the health component "mqtt" follows the telemetry subscriber's connection
// (RIA-175).
class MqttHealthIndicatorTest {

  private final MqttTelemetrySubscriber subscriber = mock(MqttTelemetrySubscriber.class);
  private final MqttHealthIndicator indicator = new MqttHealthIndicator(subscriber);

  @Requirement("RIA-175")
  @Test
  void shouldBeUpWhileConnected() {
    when(subscriber.isConnected()).thenReturn(true);

    assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
  }

  @Requirement("RIA-175")
  @Test
  void shouldBeDownWhileTheBrokerIsUnreachable() {
    when(subscriber.isConnected()).thenReturn(false);

    assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
  }
}
