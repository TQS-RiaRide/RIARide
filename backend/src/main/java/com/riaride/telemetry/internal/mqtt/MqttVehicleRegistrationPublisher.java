package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.VehicleRegistrations;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import tools.jackson.databind.json.JsonMapper;

// The MQTT adapter's registration side (RIA-1143): publishes each vehicle retained with QoS 1 on
// its registration topic, so a simulator that subscribes later still gets it. The broker keeps
// nothing across a restart (persistence false), so every announced vehicle is kept here and sent
// again on every connection. Publishing runs on the connection's own thread, so neither a request
// nor the application's startup waits for the broker. Its client id is <client-id>-registrations.
class MqttVehicleRegistrationPublisher
    implements VehicleRegistrations, SmartLifecycle, MqttCallbackExtended {

  private static final int QOS = 1;
  private static final long ACK_TIMEOUT_MS = 2_000;

  private static final Logger log = LoggerFactory.getLogger(MqttVehicleRegistrationPublisher.class);

  private final Map<String, VehicleRegistrationMessage> announced = new ConcurrentHashMap<>();
  private final JsonMapper json;
  private final Clock clock;
  private final MqttConnection connection;

  MqttVehicleRegistrationPublisher(
      TelemetryMqttProperties properties, JsonMapper json, Clock clock) {
    this.json = json;
    this.clock = clock;
    this.connection =
        new MqttConnection(
            properties,
            properties.clientId() + "-registrations",
            "mqtt-registrations",
            new MqttConnectOptions());
  }

  @Override
  public void announce(String vehicleCode, String hubId, double latitude, double longitude) {
    var message =
        VehicleRegistrationMessage.of(vehicleCode, hubId, latitude, longitude, clock.instant());
    announced.put(vehicleCode, message);
    connection.execute(() -> publish(message));
  }

  // Called on the first connection and on every automatic reconnection.
  @Override
  public void connectComplete(boolean reconnect, String serverUri) {
    connection.execute(() -> announced.values().forEach(this::publish));
  }

  // While disconnected nothing is sent: connectComplete sends everything later.
  private void publish(VehicleRegistrationMessage message) {
    var current = connection.client();
    if (current == null || !current.isConnected()) {
      return;
    }
    try {
      current
          .getTopic(message.topic())
          .publish(message.payload(json), QOS, true)
          .waitForCompletion(ACK_TIMEOUT_MS);
    } catch (MqttException failed) {
      log.warn(
          "Registration of vehicle {} not confirmed by the broker (reason {}); retrying in {} s",
          message.vehicleCode(),
          failed.getReasonCode(),
          MqttConnection.RETRY_SECONDS);
      connection.retryLater(() -> publish(message));
    }
  }

  @Override
  public synchronized void start() {
    if (connection.isRunning()) {
      return;
    }
    connection.open(this);
    connection.execute(connection::connect);
  }

  @Override
  public void connectionLost(Throwable cause) {
    log.warn("MQTT connection for registrations lost; Paho reconnects automatically");
  }

  @Override
  public void messageArrived(String topic, MqttMessage message) {
    // This adapter only publishes.
  }

  @Override
  public void deliveryComplete(IMqttDeliveryToken token) {
    // publish() waits for the acknowledgement itself.
  }

  @Override
  public void stop() {
    connection.close();
  }

  @Override
  public boolean isRunning() {
    return connection.isRunning();
  }
}
