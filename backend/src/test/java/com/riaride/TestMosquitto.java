package com.riaride;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

// One Mosquitto broker per JVM (the same image as the simulator, ADR 0006), shared by the tests
// that send telemetry over MQTT. Anonymous access is fine here: the broker only lives for the
// build.
public final class TestMosquitto {

  private static final int MQTT_PORT = 1883;
  private static final long DISCONNECT_WAIT_MILLIS = 1_000;

  // Just after the tests' fixed clock: the platform ignores readings more than a minute ahead of
  // its clock, so the timestamp follows FixedClockConfiguration.NOW instead of a literal.
  private static final Instant EMITTED_AT = FixedClockConfiguration.NOW.plusSeconds(5);

  @SuppressWarnings("resource")
  private static final GenericContainer<?> CONTAINER =
      new GenericContainer<>("eclipse-mosquitto:2.0")
          .withExposedPorts(MQTT_PORT)
          .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
          .waitingFor(Wait.forListeningPort());

  private TestMosquitto() {}

  public static synchronized String url() {
    if (!CONTAINER.isRunning()) {
      CONTAINER.start();
    }
    return "tcp://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(MQTT_PORT);
  }

  // Freezes the broker (docker pause): connections stay open but nothing is answered, as with an
  // overloaded broker or a half-open connection. Always resume it, since the broker is shared.
  public static void pause() {
    url();
    CONTAINER.getDockerClient().pauseContainerCmd(CONTAINER.getContainerId()).exec();
  }

  public static void resume() {
    CONTAINER.getDockerClient().unpauseContainerCmd(CONTAINER.getContainerId()).exec();
  }

  // Turns on the platform's MQTT adapter against this broker.
  public static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("riaride.telemetry.mqtt.enabled", () -> "true");
    registry.add("riaride.telemetry.mqtt.url", TestMosquitto::url);
    registry.add(
        "riaride.telemetry.mqtt.client-id", () -> "riaride-backend-test-" + UUID.randomUUID());
  }

  // Publishes a telemetry reading as the simulator does (contracts/mqtt/telemetry.schema.json).
  public static void publishTelemetry(String vehicleCode, int batteryPct, String hubId) {
    publishTelemetry(vehicleCode, batteryPct, hubId, "LOCKED", EMITTED_AT);
  }

  // The same with the lock state a scenario reports (RIA-58).
  public static void publishTelemetry(
      String vehicleCode, int batteryPct, String hubId, String lockState) {
    publishTelemetry(vehicleCode, batteryPct, hubId, lockState, EMITTED_AT);
  }

  // The same, with the lock state and emission time the scenario needs (RIA-54: the simulator
  // answers UNLOCK with an UNLOCKED reading).
  public static void publishTelemetry(
      String vehicleCode, int batteryPct, String hubId, String lockState, Instant emittedAt) {
    publishTelemetry(
        vehicleCode, UUID.randomUUID(), batteryPct, hubId, lockState, emittedAt, 40.6405, -8.6538);
  }

  // Every field chosen by the test: the same messageId twice is a QoS 1 redelivery (RIA-58).
  public static void publishTelemetry(
      String vehicleCode,
      UUID messageId,
      int batteryPct,
      String hubId,
      String lockState,
      Instant emittedAt,
      double lat,
      double lon) {
    var payload =
        """
        {"messageId": "%s", "emittedAt": "%s", "batteryPct": %d, "lockState": "%s",
         "hubId": %s, "position": {"lat": %s, "lon": %s}}
        """
            .formatted(
                messageId,
                emittedAt,
                batteryPct,
                lockState,
                hubId == null ? "null" : "\"" + hubId + "\"",
                lat,
                lon);
    publish("riaride/vehicles/" + vehicleCode + "/telemetry", payload);
  }

  // Publishes a fault event as the simulator does (contracts/mqtt/fault-event.schema.json). The
  // same messageId twice is a redelivery.
  public static void publishFault(String vehicleCode, String messageId, String faultCode) {
    var payload =
        """
        {"messageId": "%s", "emittedAt": "%s", "faultCode": "%s",
         "description": "Reported by the test simulator"}
        """
            .formatted(messageId, EMITTED_AT, faultCode);
    publish("riaride/vehicles/" + vehicleCode + "/events", payload);
  }

  // Disconnects on the calling thread. MqttClient.disconnect() finishes on a Paho thread that can
  // still be notifying the client's callback when the close that follows clears it, which threw a
  // NullPointerException from that thread and failed whichever test was running (RIA-1152).
  private static void disconnect(MqttClient client) throws MqttException {
    client.disconnectForcibly(DISCONNECT_WAIT_MILLIS, DISCONNECT_WAIT_MILLIS);
  }

  // Publishes any payload, valid or not, at QoS 1 and returns once the broker has acknowledged it,
  // so messages published one after the other reach the platform in that order.
  public static void publish(String topic, String payload) {
    try (var client =
        new MqttClient(
            url(), "riaride-simulator-test-" + UUID.randomUUID(), new MemoryPersistence())) {
      client.connect();
      client.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, false);
      disconnect(client);
    } catch (MqttException failed) {
      throw new IllegalStateException("Could not publish to the test broker", failed);
    }
  }

  // The payload the broker keeps retained on the topic, or empty when it keeps none: what a
  // simulator that connects now would receive (RIA-1143).
  public static Optional<String> retained(String topic) {
    var payload = new CompletableFuture<String>();
    try (var client =
        new MqttClient(
            url(), "riaride-simulator-test-" + UUID.randomUUID(), new MemoryPersistence())) {
      client.connect();
      client.subscribe(
          topic,
          1,
          (received, message) -> {
            if (message.isRetained()) {
              payload.complete(new String(message.getPayload(), StandardCharsets.UTF_8));
            }
          });
      try {
        return Optional.of(payload.get(1, TimeUnit.SECONDS));
      } catch (TimeoutException none) {
        return Optional.empty();
      } finally {
        disconnect(client);
      }
    } catch (MqttException | ExecutionException failed) {
      throw new IllegalStateException("Could not read from the test broker", failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while reading from the test broker");
    }
  }

  // Removes the retained message, as a broker restart with no persistence does.
  public static void clearRetained(String topic) {
    try (var client =
        new MqttClient(
            url(), "riaride-simulator-test-" + UUID.randomUUID(), new MemoryPersistence())) {
      client.connect();
      client.publish(topic, new byte[0], 1, true);
      disconnect(client);
    } catch (MqttException failed) {
      throw new IllegalStateException("Could not publish to the test broker", failed);
    }
  }

  // Listens as the simulator does on every vehicle's command topic (RIA-54). Open it before the
  // action that sends the command: the broker does not keep non-retained messages for late
  // subscribers.
  public static CommandRecorder recordCommands() {
    return new CommandRecorder(url());
  }

  // command is UNLOCK or LOCK, read from the payload; payload is the JSON as published.
  public record RecordedCommand(String vehicleCode, String command, String payload) {}

  public static final class CommandRecorder implements AutoCloseable {

    private static final Pattern COMMAND_TOPIC =
        Pattern.compile("riaride/vehicles/([^/]+)/commands");
    private static final Pattern COMMAND_FIELD =
        Pattern.compile("\"command\"\\s*:\\s*\"([A-Z_]+)\"");

    private final List<RecordedCommand> commands = new CopyOnWriteArrayList<>();
    private final MqttClient client;

    private CommandRecorder(String url) {
      try {
        client =
            new MqttClient(
                url, "riaride-simulator-test-" + UUID.randomUUID(), new MemoryPersistence());
        client.connect();
        client.subscribe(
            "riaride/vehicles/+/commands",
            1,
            (topic, message) -> {
              var match = COMMAND_TOPIC.matcher(topic);
              if (match.matches()) {
                var payload = new String(message.getPayload(), StandardCharsets.UTF_8);
                var command = COMMAND_FIELD.matcher(payload);
                commands.add(
                    new RecordedCommand(
                        match.group(1), command.find() ? command.group(1) : null, payload));
              }
            });
      } catch (MqttException failed) {
        throw new IllegalStateException("Could not subscribe to the test broker", failed);
      }
    }

    public List<RecordedCommand> commands() {
      return List.copyOf(commands);
    }

    @Override
    public void close() {
      try {
        disconnect(client);
        client.close();
      } catch (MqttException ignored) {
        // The broker only lives for the build.
      }
    }
  }
}
