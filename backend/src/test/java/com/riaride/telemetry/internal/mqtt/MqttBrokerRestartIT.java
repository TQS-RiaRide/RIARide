package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import com.riaride.FixedClockConfiguration;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

// Integration test (Failsafe, its own Mosquitto in Testcontainers): the broker itself restarts
// while the backend runs, unlike MqttTelemetrySubscriberIT, where only the subscriber stops. The
// subscriber must notice the lost connection, reconnect by itself and subscribe again, so telemetry
// sent after the restart is handled (RIA-59). The container is not shared: it is restarted, and the
// shared one serves other tests.
class MqttBrokerRestartIT {

  private static final int MQTT_PORT = 1883;
  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final AtomicInteger handled = new AtomicInteger();
  private int hostPort;
  private GenericContainer<?> broker;
  private MqttTelemetrySubscriber subscriber;

  @BeforeEach
  void startBroker() throws IOException {
    hostPort = freePort();
    // The same host port after the restart, so the subscriber's URL stays valid.
    broker =
        new GenericContainer<>("eclipse-mosquitto:2.0")
            .withExposedPorts(MQTT_PORT)
            .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
            .withCreateContainerCmdModifier(cmd ->
                cmd.withHostConfig(
                    HostConfig.newHostConfig()
                        .withPortBindings(
                            new PortBinding(
                                Ports.Binding.bindPort(hostPort), new ExposedPort(MQTT_PORT)))))
            .waitingFor(Wait.forListeningPort());
    broker.start();
  }

  @AfterEach
  void stopEverything() {
    if (subscriber != null) {
      subscriber.stop();
    }
    broker.stop();
  }

  @Requirement("RIA-59")
  @Test
  void shouldHandleTelemetryAgainOnceTheBrokerHasRestarted() {
    var properties =
        new TelemetryMqttProperties(
            true,
            "tcp://localhost:" + hostPort,
            "riaride-backend-restart-it-" + UUID.randomUUID(),
            null,
            null);
    subscriber = new MqttTelemetrySubscriber(properties, countingHandler());
    subscriber.start();
    await()
        .atMost(TIMEOUT)
        .pollInterval(Duration.ofMillis(500))
        .until(() -> {
          publish("EB-RESTART-1");
          return handled.get() > 0;
        });
    var before = handled.get();

    broker.getDockerClient().restartContainerCmd(broker.getContainerId()).exec();

    await()
        .atMost(TIMEOUT)
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() -> {
          publish("EB-RESTART-2");
          assertThat(handled.get()).isGreaterThan(before);
        });
  }

  private void publish(String vehicleCode) throws MqttException {
    var payload =
        """
        {"messageId": "%s", "emittedAt": "%s", "batteryPct": 50, "lockState": "LOCKED",
         "hubId": null, "position": {"lat": 40.6405, "lon": -8.6538}}
        """
            .formatted(UUID.randomUUID(), FixedClockConfiguration.NOW.plusSeconds(5));
    try (var client =
        new MqttClient(
            "tcp://localhost:" + hostPort,
            "riaride-simulator-test-" + UUID.randomUUID(),
            new MemoryPersistence())) {
      client.connect();
      client.publish(
          "riaride/vehicles/" + vehicleCode + "/telemetry",
          payload.getBytes(StandardCharsets.UTF_8),
          1,
          false);
      client.disconnectForcibly(1_000, 1_000);
    }
  }

  private TelemetryMessageHandler countingHandler() {
    var counting = mock(TelemetryMessageHandler.class);
    doAnswer(invocation -> handled.incrementAndGet()).when(counting).handle(anyString(), any());
    return counting;
  }

  private static int freePort() throws IOException {
    try (var socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }
}
