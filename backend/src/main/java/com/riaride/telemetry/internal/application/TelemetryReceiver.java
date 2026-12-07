package com.riaride.telemetry.internal.application;

/**
 * The inbound telemetry port: the only way telemetry enters the platform (guidelines 4.4).
 *
 * <p>Each simulator adapter (today the MQTT one in internal.mqtt) parses its own messages and calls
 * this port; replacing the simulator means adding an adapter that calls it, with no change to the
 * business logic behind it.
 */
public interface TelemetryReceiver {

  /**
   * Handles one reading that an adapter has parsed and validated.
   *
   * <p>A failure while handling the reading is thrown back to the adapter, so it can decide whether
   * the message is acknowledged.
   */
  void receive(TelemetryReading reading);
}
