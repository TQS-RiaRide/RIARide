package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.internal.application.TelemetryReceiver;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

// Wires the MQTT adapter. With riaride.telemetry.mqtt.enabled=false (most tests) nothing connects.
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TelemetryMqttProperties.class)
@ConditionalOnBooleanProperty("riaride.telemetry.mqtt.enabled")
class TelemetryMqttConfiguration {

  @Bean
  TelemetryMessageHandler telemetryMessageHandler(JsonMapper json, TelemetryReceiver receiver) {
    return new TelemetryMessageHandler(
        new TelemetryMessageMapper(json), new FaultMessageMapper(json), receiver);
  }

  @Bean
  MqttTelemetrySubscriber mqttTelemetrySubscriber(
      TelemetryMqttProperties properties, TelemetryMessageHandler handler) {
    return new MqttTelemetrySubscriber(properties, handler);
  }

  @Bean
  MqttHealthIndicator mqttHealthIndicator(MqttTelemetrySubscriber subscriber) {
    return new MqttHealthIndicator(subscriber);
  }

  // Only one VehicleCommands bean exists at a time (DisabledMqttConfiguration has the opposite
  // condition); @Primary states which one wins, for readers and tools that do not evaluate it.
  @Bean
  @Primary
  MqttVehicleCommandPublisher mqttVehicleCommandPublisher(
      TelemetryMqttProperties properties, JsonMapper json, Clock clock) {
    return new MqttVehicleCommandPublisher(properties, json, clock);
  }

  // The same holds for VehicleRegistrations.
  @Bean
  @Primary
  MqttVehicleRegistrationPublisher mqttVehicleRegistrationPublisher(
      TelemetryMqttProperties properties, JsonMapper json, Clock clock) {
    return new MqttVehicleRegistrationPublisher(properties, json, clock);
  }
}
