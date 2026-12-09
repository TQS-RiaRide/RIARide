package com.riaride.telemetry.internal.application;

// The inbound telemetry port: the only way telemetry (readings and fault reports) enters the
// platform (guidelines 4.4). Each simulator adapter (today the MQTT one in internal.mqtt) parses
// its own messages and calls this port; replacing the simulator means adding an adapter that calls
// it, with no change to the business logic behind it. A failure while handling a reading or a
// fault is thrown back to the adapter, so it can decide whether the message is acknowledged.
public interface TelemetryReceiver {

  void receive(TelemetryReading reading);

  void receiveFault(FaultReport report);
}
