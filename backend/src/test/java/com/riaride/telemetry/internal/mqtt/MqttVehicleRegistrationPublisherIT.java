package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.MqttContracts;
import com.riaride.TestMosquitto;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

// Integration test (Failsafe): registrations against a real Mosquitto broker (RIA-1143). They are
// retained, so a simulator that starts later still learns of every bike.
class MqttVehicleRegistrationPublisherIT {

  private static final Duration MQTT_DELIVERY = Duration.ofSeconds(10);

  private final String code = "EB-" + UUID.randomUUID().toString().substring(0, 8);
  private final String topic = "riaride/vehicles/" + code + "/registration";

  private MqttVehicleRegistrationPublisher publisher;

  @BeforeEach
  void setUp() {
    var properties =
        new TelemetryMqttProperties(
            true, TestMosquitto.url(), "riaride-test-" + UUID.randomUUID(), null, null);
    publisher =
        new MqttVehicleRegistrationPublisher(
            properties, JsonMapper.builder().build(), Clock.systemUTC());
  }

  @AfterEach
  void tearDown() {
    publisher.stop();
    TestMosquitto.clearRetained(topic);
  }

  private void awaitRetained() {
    await().atMost(MQTT_DELIVERY).until(() -> TestMosquitto.retained(topic).isPresent());
  }

  @Requirement("RIA-57")
  @Test
  void shouldRetainTheRegistrationForALaterSubscriber() {
    publisher.start();

    publisher.announce(code, null, 40.6443, -8.6455);

    awaitRetained();
    assertThat(MqttContracts.registrationViolations(TestMosquitto.retained(topic).orElseThrow()))
        .isEmpty();
  }

  @Requirement("RIA-57")
  @Test
  void shouldPublishOnConnectWhatWasAnnouncedBefore() {
    publisher.announce(code, null, 40.6443, -8.6455);

    publisher.start();

    awaitRetained();
  }

  // The broker keeps no state across restarts (persistence false), so every connection publishes
  // them all again.
  @Requirement("RIA-57")
  @Test
  void shouldPublishAgainAfterReconnecting() {
    publisher.start();
    publisher.announce(code, null, 40.6443, -8.6455);
    awaitRetained();
    TestMosquitto.clearRetained(topic);

    publisher.connectComplete(true, TestMosquitto.url());

    awaitRetained();
  }
}
