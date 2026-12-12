package com.riaride.telemetry.internal.mqtt;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

// The health component "mqtt" (RIA-175): UP while the telemetry subscriber is connected to the
// broker. While the broker is unreachable the adapter retries every 5 s, so this turns UP again on
// its own. The broker's address is not shown: it may hold credentials.
class MqttHealthIndicator implements HealthIndicator {

  private final MqttTelemetrySubscriber subscriber;

  MqttHealthIndicator(MqttTelemetrySubscriber subscriber) {
    this.subscriber = subscriber;
  }

  @Override
  public Health health() {
    return subscriber.isConnected() ? Health.up().build() : Health.down().build();
  }
}
